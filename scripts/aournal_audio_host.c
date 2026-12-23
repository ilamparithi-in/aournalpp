#define _GNU_SOURCE
#include <aaudio/AAudio.h>
#include <android/log.h>
#include <dlfcn.h>
#include <errno.h>
#include <jni.h>
#include <math.h>
#include <poll.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/stat.h>
#include <sys/time.h>
#include <sys/types.h>
#include <sys/un.h>
#include <unistd.h>

#include "aournal_audio_protocol.h"

#define LOG_TAG "AournalAudioHost"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

/* API 28+ optional AAudioStreamBuilder setters loaded dynamically for minSdk=26 compatibility */
typedef void (*FnSetUsage)(AAudioStreamBuilder*, aaudio_usage_t);
typedef void (*FnSetContentType)(AAudioStreamBuilder*, aaudio_content_type_t);
typedef void (*FnSetInputPreset)(AAudioStreamBuilder*, aaudio_input_preset_t);

static FnSetUsage g_set_usage = NULL;
static FnSetContentType g_set_content_type = NULL;
static FnSetInputPreset g_set_input_preset = NULL;
static pthread_once_t g_syms_once = PTHREAD_ONCE_INIT;

static void load_optional_aaudio_syms(void) {
    void* handle = dlopen("libaaudio.so", RTLD_LAZY | RTLD_LOCAL);
    if (!handle) {
        return;
    }
    g_set_usage = (FnSetUsage)dlsym(handle, "AAudioStreamBuilder_setUsage");
    g_set_content_type = (FnSetContentType)dlsym(handle, "AAudioStreamBuilder_setContentType");
    g_set_input_preset = (FnSetInputPreset)dlsym(handle, "AAudioStreamBuilder_setInputPreset");
}

/* Lock-free single-producer single-consumer float ring buffer */
#define RING_CAPACITY 65536u /* power of 2 */
#define RING_MASK (RING_CAPACITY - 1u)

typedef struct FloatRing {
    float data[RING_CAPACITY];
    atomic_uint write_pos;
    atomic_uint read_pos;
} FloatRing;

static inline void ring_init(FloatRing* r) {
    atomic_store_explicit(&r->write_pos, 0u, memory_order_relaxed);
    atomic_store_explicit(&r->read_pos, 0u, memory_order_relaxed);
}

static inline uint32_t ring_read_avail(const FloatRing* r) {
    uint32_t w = atomic_load_explicit(&r->write_pos, memory_order_acquire);
    uint32_t rd = atomic_load_explicit(&r->read_pos, memory_order_relaxed);
    return w - rd;
}

static inline uint32_t ring_write_avail(const FloatRing* r) {
    uint32_t w = atomic_load_explicit(&r->write_pos, memory_order_relaxed);
    uint32_t rd = atomic_load_explicit(&r->read_pos, memory_order_acquire);
    return RING_CAPACITY - (w - rd);
}

static inline uint32_t ring_write(FloatRing* r, const float* src, uint32_t count) {
    uint32_t avail = ring_write_avail(r);
    if (count > avail) count = avail;
    if (count == 0u) return 0u;
    uint32_t w = atomic_load_explicit(&r->write_pos, memory_order_relaxed);
    uint32_t idx = w & RING_MASK;
    uint32_t first = RING_CAPACITY - idx;
    if (first > count) first = count;
    memcpy(&r->data[idx], src, first * sizeof(float));
    if (count > first) {
        memcpy(&r->data[0], src + first, (count - first) * sizeof(float));
    }
    atomic_store_explicit(&r->write_pos, w + count, memory_order_release);
    return count;
}

static inline uint32_t ring_read(FloatRing* r, float* dst, uint32_t count) {
    uint32_t avail = ring_read_avail(r);
    if (count > avail) count = avail;
    if (count == 0u) return 0u;
    uint32_t rd = atomic_load_explicit(&r->read_pos, memory_order_relaxed);
    uint32_t idx = rd & RING_MASK;
    uint32_t first = RING_CAPACITY - idx;
    if (first > count) first = count;
    memcpy(dst, &r->data[idx], first * sizeof(float));
    if (count > first) {
        memcpy(dst + first, &r->data[0], (count - first) * sizeof(float));
    }
    atomic_store_explicit(&r->read_pos, rd + count, memory_order_release);
    return count;
}

/* Global host state */
static JavaVM* g_jvm = NULL;
static jobject g_server_obj = NULL;
static jmethodID g_mid_check_perm = NULL;
static jmethodID g_mid_rec_state = NULL;
static jmethodID g_mid_resolve_input_device = NULL;
static jmethodID g_mid_resolve_input_channels = NULL;

static pthread_mutex_t g_state_lock = PTHREAD_MUTEX_INITIALIZER;
static int g_listen_fd = -1;
static char g_socket_path[sizeof(((struct sockaddr_un*)0)->sun_path)];
static pthread_t g_accept_thread;
static atomic_bool g_running = false;
static atomic_int g_input_channels = (int)AOURNAL_AUDIO_DEFAULT_INPUT_CHANNELS;
static atomic_int g_active_recordings = 0;

/* JNI attachment helper */
static JNIEnv* attach_jni(bool* did_attach) {
    *did_attach = false;
    if (!g_jvm) return NULL;
    JNIEnv* env = NULL;
    jint res = (*g_jvm)->GetEnv(g_jvm, (void**)&env, JNI_VERSION_1_6);
    if (res == JNI_EDETACHED) {
        if ((*g_jvm)->AttachCurrentThread(g_jvm, &env, NULL) == JNI_OK) {
            *did_attach = true;
            return env;
        }
        return NULL;
    }
    return (res == JNI_OK) ? env : NULL;
}

static void detach_jni(bool did_attach) {
    if (did_attach && g_jvm) {
        (*g_jvm)->DetachCurrentThread(g_jvm);
    }
}

static bool jni_check_record_permission(void) {
    if (!g_server_obj || !g_mid_check_perm) return false;
    bool did_attach = false;
    JNIEnv* env = attach_jni(&did_attach);
    if (!env) return false;
    jboolean allowed = (*env)->CallBooleanMethod(env, g_server_obj, g_mid_check_perm);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        allowed = JNI_FALSE;
    }
    detach_jni(did_attach);
    return allowed == JNI_TRUE;
}

static void jni_notify_recording_state(bool recording) {
    if (!g_server_obj || !g_mid_rec_state) return;
    bool did_attach = false;
    JNIEnv* env = attach_jni(&did_attach);
    if (!env) return;
    (*env)->CallVoidMethod(env, g_server_obj, g_mid_rec_state, recording ? JNI_TRUE : JNI_FALSE);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
    }
    detach_jni(did_attach);
}

static int32_t jni_resolve_input_device_id(void) {
    if (!g_server_obj || !g_mid_resolve_input_device) return AAUDIO_UNSPECIFIED;
    bool did_attach = false;
    JNIEnv* env = attach_jni(&did_attach);
    if (!env) return AAUDIO_UNSPECIFIED;
    jint dev_id = (*env)->CallIntMethod(env, g_server_obj, g_mid_resolve_input_device);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        dev_id = AAUDIO_UNSPECIFIED;
    }
    detach_jni(did_attach);
    return (dev_id > 0) ? (int32_t)dev_id : AAUDIO_UNSPECIFIED;
}

static uint32_t jni_resolve_input_channels(void) {
    uint32_t fallback = (uint32_t)atomic_load(&g_input_channels);
    if (fallback != 2u) fallback = 1u;
    if (!g_server_obj || !g_mid_resolve_input_channels) return fallback;
    bool did_attach = false;
    JNIEnv* env = attach_jni(&did_attach);
    if (!env) return fallback;
    jint ch = (*env)->CallIntMethod(env, g_server_obj, g_mid_resolve_input_channels);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        ch = (jint)fallback;
    }
    detach_jni(did_attach);
    return (ch == 2) ? 2u : 1u;
}

static void inc_active_recording(void) {
    int prev = atomic_fetch_add(&g_active_recordings, 1);
    if (prev == 0) {
        jni_notify_recording_state(true);
    }
}

static void dec_active_recording(void) {
    int prev = atomic_fetch_sub(&g_active_recordings, 1);
    if (prev == 1) {
        jni_notify_recording_state(false);
    }
}

/* Exact socket read/write helpers */
static bool send_all(int fd, const void* buf, size_t len) {
    const uint8_t* p = (const uint8_t*)buf;
    size_t sent = 0;
    while (sent < len) {
        ssize_t n = send(fd, p + sent, len - sent, MSG_NOSIGNAL);
        if (n < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (n == 0) return false;
        sent += (size_t)n;
    }
    return true;
}

static bool recv_all(int fd, void* buf, size_t len) {
    uint8_t* p = (uint8_t*)buf;
    size_t got = 0;
    while (got < len) {
        ssize_t n = recv(fd, p + got, len - got, 0);
        if (n < 0) {
            if (errno == EINTR) continue;
            return false;
        }
        if (n == 0) return false;
        got += (size_t)n;
    }
    return true;
}

static bool send_msg(int fd, uint16_t type, uint32_t stream_id, const void* payload, uint32_t len) {
    AournalAudioHeader hdr;
    hdr.magic = AOURNAL_AUDIO_MAGIC;
    hdr.type = type;
    hdr.flags = 0;
    hdr.payload_len = len;
    hdr.stream_id = stream_id;
    if (!send_all(fd, &hdr, sizeof(hdr))) return false;
    if (len > 0 && payload != NULL) {
        if (!send_all(fd, payload, len)) return false;
    }
    return true;
}

static bool recv_header(int fd, AournalAudioHeader* hdr) {
    if (!recv_all(fd, hdr, sizeof(*hdr))) return false;
    if (hdr->magic != AOURNAL_AUDIO_MAGIC) return false;
    if (hdr->payload_len > AOURNAL_AUDIO_MAX_PAYLOAD_BYTES) return false;
    return true;
}

/* Per-connection audio session */
typedef struct AudioSession {
    int client_fd;
    uint32_t stream_id;
    uint32_t direction;       /* AOURNAL_AUDIO_DIR_INPUT or OUTPUT */
    uint32_t client_channels; /* 1 or 2 */
    uint32_t client_rate;     /* e.g. 44100 or 48000 */
    uint32_t frames_per_buf;

    AAudioStream* stream;
    uint32_t dev_channels;
    uint32_t dev_rate;
    aaudio_format_t dev_format;

    FloatRing ring;
    atomic_bool stream_active;
    atomic_bool stop_requested;
    atomic_bool stream_ended;
    atomic_bool needs_reopen;
    bool counting_as_recording;

    /* Scratch buffer for callback conversion (allocated at stream open, never in callback) */
    float* cb_scratch;
    uint32_t cb_scratch_floats;

    /* Resampler state (runs on pump thread, never in callback) */
    double resample_phase;
    float resample_prev[2];
    bool resample_has_prev;

    /* Output jitter buffer & credit-based pacing state */
    atomic_ullong out_consumed_frames; /* Real device frames consumed by AAudio callback */
    uint64_t out_credited_client_frames;
    uint32_t out_target_client_frames;
    uint32_t out_prefill_dev_frames;
    uint32_t out_target_dev_frames;
    bool out_stream_started;

    pthread_t ctrl_thread;
} AudioSession;

static aaudio_data_callback_result_t aaudio_data_cb(
    AAudioStream* stream,
    void* user_data,
    void* audio_data,
    int32_t num_frames
) {
    (void)stream;
    AudioSession* s = (AudioSession*)user_data;
    if (!s || num_frames <= 0) return AAUDIO_CALLBACK_RESULT_CONTINUE;

    uint32_t frames = (uint32_t)num_frames;
    uint32_t ch = s->dev_channels;
    uint32_t samples = frames * ch;

    if (s->direction == AOURNAL_AUDIO_DIR_INPUT) {
        if (s->dev_format == AAUDIO_FORMAT_PCM_FLOAT) {
            ring_write(&s->ring, (const float*)audio_data, samples);
        } else if (s->dev_format == AAUDIO_FORMAT_PCM_I16 && s->cb_scratch) {
            uint32_t n = samples <= s->cb_scratch_floats ? samples : s->cb_scratch_floats;
            const int16_t* src = (const int16_t*)audio_data;
            for (uint32_t i = 0; i < n; ++i) {
                s->cb_scratch[i] = (float)src[i] / 32768.0f;
            }
            ring_write(&s->ring, s->cb_scratch, n);
        }
    } else {
        /* OUTPUT */
        if (s->dev_format == AAUDIO_FORMAT_PCM_FLOAT) {
            float* dst = (float*)audio_data;
            uint32_t got = ring_read(&s->ring, dst, samples);
            if (got > 0u && ch > 0u) {
                atomic_fetch_add_explicit(&s->out_consumed_frames, (unsigned long long)(got / ch), memory_order_release);
            }
            if (got < samples) {
                memset(dst + got, 0, (samples - got) * sizeof(float));
            }
        } else if (s->dev_format == AAUDIO_FORMAT_PCM_I16 && s->cb_scratch) {
            uint32_t n = samples <= s->cb_scratch_floats ? samples : s->cb_scratch_floats;
            uint32_t got = ring_read(&s->ring, s->cb_scratch, n);
            if (got > 0u && ch > 0u) {
                atomic_fetch_add_explicit(&s->out_consumed_frames, (unsigned long long)(got / ch), memory_order_release);
            }
            int16_t* dst = (int16_t*)audio_data;
            for (uint32_t i = 0; i < got; ++i) {
                float v = s->cb_scratch[i];
                if (v > 1.0f) v = 1.0f;
                if (v < -1.0f) v = -1.0f;
                dst[i] = (int16_t)lrintf(v * 32767.0f);
            }
            if (got < samples) {
                memset(dst + got, 0, (samples - got) * sizeof(int16_t));
            }
        }
    }

    return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

static void aaudio_error_cb(AAudioStream* stream, void* user_data, aaudio_result_t error) {
    (void)stream;
    AudioSession* s = (AudioSession*)user_data;
    if (!s) return;
    if (error == AAUDIO_ERROR_DISCONNECTED) {
        LOGW("AAudio stream disconnected; scheduling reopen");
        atomic_store(&s->needs_reopen, true);
    } else {
        LOGW("AAudio stream error: %s (%d)", AAudio_convertResultToText(error), error);
    }
}

static void close_aaudio_stream(AudioSession* s) {
    if (s->stream) {
        AAudioStream_requestStop(s->stream);
        AAudioStream_close(s->stream);
        s->stream = NULL;
    }
    free(s->cb_scratch);
    s->cb_scratch = NULL;
    s->cb_scratch_floats = 0;
}

static bool open_aaudio_stream(AudioSession* s) {
    pthread_once(&g_syms_once, load_optional_aaudio_syms);

    AAudioStreamBuilder* builder = NULL;
    aaudio_result_t res = AAudio_createStreamBuilder(&builder);
    if (res != AAUDIO_OK || !builder) {
        LOGE("AAudio_createStreamBuilder failed: %s", AAudio_convertResultToText(res));
        return false;
    }

    aaudio_direction_t dir = (s->direction == AOURNAL_AUDIO_DIR_INPUT)
        ? AAUDIO_DIRECTION_INPUT
        : AAUDIO_DIRECTION_OUTPUT;

    int32_t hw_channels = (int32_t)s->client_channels;
    int32_t selected_dev_id = AAUDIO_UNSPECIFIED;
    if (dir == AAUDIO_DIRECTION_INPUT) {
        selected_dev_id = jni_resolve_input_device_id();
        uint32_t effective_ch = jni_resolve_input_channels();
        if (hw_channels > (int32_t)effective_ch) {
            LOGI("Clamping input hardware channels from %d to %u for selected mic capabilities",
                 hw_channels, effective_ch);
            hw_channels = (int32_t)effective_ch;
        }
        if (selected_dev_id > 0) {
            AAudioStreamBuilder_setDeviceId(builder, selected_dev_id);
        }
    }

    AAudioStreamBuilder_setDirection(builder, dir);
    AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_FLOAT);
    AAudioStreamBuilder_setSampleRate(builder, (int32_t)s->client_rate);
    AAudioStreamBuilder_setChannelCount(builder, hw_channels);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setDataCallback(builder, aaudio_data_cb, s);
    AAudioStreamBuilder_setErrorCallback(builder, aaudio_error_cb, s);

    if (dir == AAUDIO_DIRECTION_INPUT) {
        if (g_set_input_preset) {
            g_set_input_preset(builder, AAUDIO_INPUT_PRESET_VOICE_RECOGNITION);
        }
    } else {
        if (g_set_usage) {
            g_set_usage(builder, AAUDIO_USAGE_MEDIA);
        }
        if (g_set_content_type) {
            g_set_content_type(builder, AAUDIO_CONTENT_TYPE_SPEECH);
        }
    }

    AAudioStream* stream = NULL;
    res = AAudioStreamBuilder_openStream(builder, &stream);
    AAudioStreamBuilder_delete(builder);

    if (res != AAUDIO_OK || !stream) {
        LOGE("AAudioStreamBuilder_openStream failed (dir=%d, rate=%u, ch=%u): %s",
             dir, s->client_rate, s->client_channels, AAudio_convertResultToText(res));
        return false;
    }

    s->stream = stream;
    s->dev_rate = (uint32_t)AAudioStream_getSampleRate(stream);
    s->dev_channels = (uint32_t)AAudioStream_getChannelCount(stream);
    s->dev_format = AAudioStream_getFormat(stream);

    if (s->dev_rate == 0) s->dev_rate = s->client_rate;
    if (s->dev_channels == 0) s->dev_channels = s->client_channels;

    /* Allocate generous scratch buffer for int16 <-> float conversion in callback */
    int32_t burst = AAudioStream_getFramesPerBurst(stream);
    if (burst < 1024) burst = 1024;
    uint32_t scratch_frames = (uint32_t)burst * 8u;
    if (scratch_frames < 8192u) scratch_frames = 8192u;
    s->cb_scratch_floats = scratch_frames * s->dev_channels;
    s->cb_scratch = (float*)calloc(s->cb_scratch_floats, sizeof(float));

    s->resample_phase = 0.0;
    s->resample_prev[0] = 0.0f;
    s->resample_prev[1] = 0.0f;
    s->resample_has_prev = false;

    LOGI("Opened AAudio stream: dir=%s devId=%d req=%uHz/%uch dev=%uHz/%uch fmt=%d burst=%d",
         dir == AAUDIO_DIRECTION_INPUT ? "IN" : "OUT",
         selected_dev_id,
         s->client_rate, s->client_channels,
         s->dev_rate, s->dev_channels, s->dev_format, burst);
    return true;
}

static void compute_output_buffer_params(AudioSession* s) {
    uint32_t dev_ch = s->dev_channels > 0 ? s->dev_channels : 1u;
    uint32_t max_dev_frames = RING_CAPACITY / dev_ch;
    /* Keep jitter buffer tight (~160 ms) and leave headroom for brief bursts */
    uint32_t cap_dev_frames = max_dev_frames / 2u;
    if (cap_dev_frames == 0u) cap_dev_frames = 1u;

    uint32_t target_dev = (uint32_t)(((uint64_t)s->dev_rate * AOURNAL_AUDIO_OUTPUT_TARGET_MS) / 1000u);
    if (target_dev < 2048u) target_dev = 2048u;
    if (target_dev > cap_dev_frames) target_dev = cap_dev_frames;

    uint32_t prefill_dev = (uint32_t)(((uint64_t)s->dev_rate * AOURNAL_AUDIO_OUTPUT_PREFILL_MS) / 1000u);
    if (prefill_dev < 512u) prefill_dev = 512u;
    if (prefill_dev > target_dev / 2u) prefill_dev = target_dev / 2u;

    uint32_t target_client = (uint32_t)(((uint64_t)target_dev * s->client_rate) / (s->dev_rate > 0 ? s->dev_rate : s->client_rate));
    uint32_t min_client = s->frames_per_buf > 0 ? s->frames_per_buf * 2u : 512u;
    if (target_client < min_client) target_client = min_client;
    if (target_client > max_dev_frames) target_client = max_dev_frames;

    s->out_target_dev_frames = target_dev;
    s->out_prefill_dev_frames = prefill_dev;
    s->out_target_client_frames = target_client;
    LOGI("Output pacing configured: target=%u dev frames (%ums), prefill=%u dev frames (%ums), initial credit=%u client frames",
         s->out_target_dev_frames, AOURNAL_AUDIO_OUTPUT_TARGET_MS,
         s->out_prefill_dev_frames, AOURNAL_AUDIO_OUTPUT_PREFILL_MS,
         s->out_target_client_frames);
}

static void maybe_start_output_stream(AudioSession* s) {
    if (!atomic_load(&s->stream_active) || s->out_stream_started || !s->stream) return;
    uint32_t ch = s->dev_channels > 0 ? s->dev_channels : 1u;
    uint32_t queued_frames = ring_read_avail(&s->ring) / ch;
    bool ended = atomic_load(&s->stream_ended);
    if (queued_frames >= s->out_prefill_dev_frames || (ended && queued_frames > 0u)) {
        aaudio_result_t r = AAudioStream_requestStart(s->stream);
        if (r == AAUDIO_OK) {
            s->out_stream_started = true;
            LOGI("Started output AAudio stream after prefill of %u frames (ended=%d)",
                 queued_frames, ended ? 1 : 0);
        } else {
            LOGE("Deferred output AAudioStream_requestStart failed: %s", AAudio_convertResultToText(r));
            AournalAudioStatusMsg st = { AOURNAL_AUDIO_ERR_UNAVAILABLE };
            send_msg(s->client_fd, AOURNAL_MSG_STATUS, s->stream_id, &st, sizeof(st));
            atomic_store(&s->stream_active, false);
            atomic_store(&s->stop_requested, true);
        }
    }
}

static bool flush_output_credit(AudioSession* s) {
    if (!atomic_load(&s->stream_active) || s->dev_rate == 0u) return true;
    uint64_t consumed_dev = (uint64_t)atomic_load_explicit(&s->out_consumed_frames, memory_order_acquire);
    uint64_t consumed_client = (uint64_t)((double)consumed_dev * (double)s->client_rate / (double)s->dev_rate);
    if (consumed_client <= s->out_credited_client_frames) return true;
    uint64_t owed = consumed_client - s->out_credited_client_frames;
    uint32_t min_grant = 256u;
    if (s->frames_per_buf > 0u && s->frames_per_buf < min_grant) {
        min_grant = s->frames_per_buf;
    }
    if (owed < min_grant) return true;
    if (owed > s->out_target_client_frames) {
        owed = s->out_target_client_frames;
    }
    AournalAudioCreditMsg msg = { (uint32_t)owed };
    if (!send_msg(s->client_fd, AOURNAL_MSG_OUTPUT_CREDIT, s->stream_id, &msg, sizeof(msg))) {
        return false;
    }
    s->out_credited_client_frames += owed;
    return true;
}

/* Convert interleaved channel count between src_ch and dst_ch */
static uint32_t convert_channels(
    const float* src,
    uint32_t frames,
    uint32_t src_ch,
    float* dst,
    uint32_t dst_ch
) {
    if (src_ch == dst_ch) {
        memcpy(dst, src, (size_t)frames * src_ch * sizeof(float));
        return frames;
    }
    if (src_ch == 2 && dst_ch == 1) {
        for (uint32_t i = 0; i < frames; ++i) {
            dst[i] = 0.5f * (src[i * 2] + src[i * 2 + 1]);
        }
        return frames;
    }
    if (src_ch == 1 && dst_ch == 2) {
        for (uint32_t i = 0; i < frames; ++i) {
            float v = src[i];
            dst[i * 2] = v;
            dst[i * 2 + 1] = v;
        }
        return frames;
    }
    /* General fallback: copy up to min channels, zero-fill remainder */
    uint32_t min_ch = src_ch < dst_ch ? src_ch : dst_ch;
    for (uint32_t i = 0; i < frames; ++i) {
        for (uint32_t c = 0; c < min_ch; ++c) {
            dst[i * dst_ch + c] = src[i * src_ch + c];
        }
        for (uint32_t c = min_ch; c < dst_ch; ++c) {
            dst[i * dst_ch + c] = 0.0f;
        }
    }
    return frames;
}

/* Stateful linear resampler (src_rate -> dst_rate) for 1 or 2 channels */
static uint32_t resample_linear(
    AudioSession* s,
    const float* src,
    uint32_t in_frames,
    uint32_t src_rate,
    float* dst,
    uint32_t max_out_frames,
    uint32_t dst_rate,
    uint32_t ch
) {
    if (in_frames == 0 || max_out_frames == 0 || ch == 0) return 0;
    if (src_rate == dst_rate) {
        uint32_t n = in_frames < max_out_frames ? in_frames : max_out_frames;
        memcpy(dst, src, (size_t)n * ch * sizeof(float));
        return n;
    }

    double step = (double)src_rate / (double)dst_rate;
    double pos = s->resample_phase;
    uint32_t out = 0;

    while (out < max_out_frames) {
        int32_t idx0 = (int32_t)floor(pos);
        if (idx0 + 1 >= (int32_t)in_frames) break;
        float frac = (float)(pos - (double)idx0);

        for (uint32_t c = 0; c < ch; ++c) {
            uint32_t pc = c < 2 ? c : 0;
            float a = (idx0 < 0 && s->resample_has_prev)
                ? s->resample_prev[pc]
                : src[(idx0 < 0 ? 0 : idx0) * ch + c];
            float b = src[(idx0 + 1) * ch + c];
            dst[out * ch + c] = a + frac * (b - a);
        }
        out++;
        pos += step;
    }

    for (uint32_t c = 0; c < ch && c < 2; ++c) {
        s->resample_prev[c] = src[(in_frames - 1u) * ch + c];
    }
    s->resample_has_prev = true;
    s->resample_phase = pos - (double)in_frames;
    return out;
}

static void* output_ctrl_thread(void* arg) {
    AudioSession* s = (AudioSession*)arg;
    uint32_t max_ch = 8u; /* Generous cap for route changes on reopen */
    uint32_t max_frames = AOURNAL_AUDIO_MAX_PAYLOAD_BYTES / (sizeof(float) * (s->client_channels > 0 ? s->client_channels : 1));
    float* raw_buf = (float*)malloc(AOURNAL_AUDIO_MAX_PAYLOAD_BYTES);
    float* ch_buf = (float*)malloc((size_t)max_frames * max_ch * sizeof(float));
    uint32_t out_cap = (uint32_t)((double)max_frames * 4.0 + 64.0);
    float* out_buf = (float*)malloc((size_t)out_cap * max_ch * sizeof(float));

    if (!raw_buf || !ch_buf || !out_buf) {
        free(raw_buf); free(ch_buf); free(out_buf);
        return NULL;
    }

    while (!atomic_load(&s->stop_requested) && atomic_load(&g_running)) {
        if (atomic_load(&s->stream_active)) {
            if (atomic_exchange(&s->needs_reopen, false)) {
                uint32_t ch = s->dev_channels > 0 ? s->dev_channels : 1u;
                uint32_t dropped = ring_read_avail(&s->ring) / ch;
                ring_init(&s->ring);
                if (dropped > 0u) {
                    atomic_fetch_add_explicit(&s->out_consumed_frames, (unsigned long long)dropped, memory_order_release);
                }
                close_aaudio_stream(s);
                s->out_stream_started = false;
                if (open_aaudio_stream(s) && s->stream) {
                    compute_output_buffer_params(s);
                    maybe_start_output_stream(s);
                } else {
                    atomic_store(&s->stop_requested, true);
                    break;
                }
            }
            maybe_start_output_stream(s);
            if (!flush_output_credit(s)) {
                atomic_store(&s->stop_requested, true);
                break;
            }
        }

        struct pollfd pfd;
        pfd.fd = s->client_fd;
        pfd.events = POLLIN;
        pfd.revents = 0;
        int pr = poll(&pfd, 1, 5);
        if (pr < 0) {
            if (errno == EINTR) continue;
            atomic_store(&s->stop_requested, true);
            break;
        }
        if (pr == 0) {
            continue;
        }
        if ((pfd.revents & (POLLERR | POLLNVAL)) != 0 || ((pfd.revents & POLLHUP) != 0 && (pfd.revents & POLLIN) == 0)) {
            atomic_store(&s->stop_requested, true);
            break;
        }

        AournalAudioHeader hdr;
        if (!recv_header(s->client_fd, &hdr)) {
            atomic_store(&s->stop_requested, true);
            break;
        }

        if (hdr.type == AOURNAL_MSG_PCM_DATA) {
            if (!recv_all(s->client_fd, raw_buf, hdr.payload_len)) {
                atomic_store(&s->stop_requested, true);
                break;
            }
            if (hdr.payload_len == 0 || !atomic_load(&s->stream_active)) continue;
            uint32_t in_frames = hdr.payload_len / (sizeof(float) * s->client_channels);
            if (in_frames == 0 || s->dev_channels == 0 || s->dev_channels > max_ch) continue;

            convert_channels(raw_buf, in_frames, s->client_channels, ch_buf, s->dev_channels);
            uint32_t res_frames = resample_linear(
                s, ch_buf, in_frames, s->client_rate,
                out_buf, out_cap, s->dev_rate, s->dev_channels
            );
            uint32_t total_samples = res_frames * s->dev_channels;
            uint32_t written = 0;
            while (written < total_samples && !atomic_load(&s->stop_requested) && atomic_load(&s->stream_active)) {
                if (atomic_exchange(&s->needs_reopen, false)) {
                    uint32_t ch = s->dev_channels > 0 ? s->dev_channels : 1u;
                    uint32_t dropped = ring_read_avail(&s->ring) / ch;
                    ring_init(&s->ring);
                    if (dropped > 0u) {
                        atomic_fetch_add_explicit(&s->out_consumed_frames, (unsigned long long)dropped, memory_order_release);
                    }
                    close_aaudio_stream(s);
                    s->out_stream_started = false;
                    if (open_aaudio_stream(s) && s->stream) {
                        compute_output_buffer_params(s);
                        maybe_start_output_stream(s);
                    }
                    break; /* Drop stale partial frame built for old route */
                }
                uint32_t w = ring_write(&s->ring, out_buf + written, total_samples - written);
                written += w;
                maybe_start_output_stream(s);
                if (!flush_output_credit(s)) {
                    atomic_store(&s->stop_requested, true);
                    break;
                }
                if (written < total_samples) {
                    usleep(2000);
                }
            }
        } else {
            if (hdr.payload_len > 0) {
                /* Drain unexpected payload */
                if (!recv_all(s->client_fd, raw_buf, hdr.payload_len)) {
                    atomic_store(&s->stop_requested, true);
                    break;
                }
            }
            if (hdr.type == AOURNAL_MSG_START) {
                if (s->stream) {
                    ring_init(&s->ring);
                    atomic_store_explicit(&s->out_consumed_frames, 0ull, memory_order_relaxed);
                    s->out_credited_client_frames = 0ull;
                    s->out_stream_started = false;
                    atomic_store(&s->stream_ended, false);
                    compute_output_buffer_params(s);

                    AournalAudioStatusMsg st = { AOURNAL_AUDIO_OK };
                    if (!send_msg(s->client_fd, AOURNAL_MSG_STATUS, s->stream_id, &st, sizeof(st))) {
                        atomic_store(&s->stop_requested, true);
                        break;
                    }
                    atomic_store(&s->stream_active, true);

                    AournalAudioCreditMsg credit = { s->out_target_client_frames };
                    if (!send_msg(s->client_fd, AOURNAL_MSG_OUTPUT_CREDIT, s->stream_id, &credit, sizeof(credit))) {
                        atomic_store(&s->stop_requested, true);
                        break;
                    }
                }
            } else if (hdr.type == AOURNAL_MSG_STOP || hdr.type == AOURNAL_MSG_ABORT) {
                atomic_store(&s->stream_active, false);
                atomic_store(&s->stop_requested, true);
                if (s->stream) AAudioStream_requestStop(s->stream);
                break;
            } else if (hdr.type == AOURNAL_MSG_CLOSE) {
                atomic_store(&s->stream_active, false);
                atomic_store(&s->stop_requested, true);
                break;
            } else if (hdr.type == AOURNAL_MSG_STREAM_ENDED) {
                atomic_store(&s->stream_ended, true);
                maybe_start_output_stream(s);
            }
        }
    }

    free(raw_buf);
    free(ch_buf);
    free(out_buf);
    return NULL;
}

static void* input_ctrl_thread(void* arg) {
    AudioSession* s = (AudioSession*)arg;
    uint8_t discard[2048];
    while (!atomic_load(&s->stop_requested) && atomic_load(&g_running)) {
        AournalAudioHeader hdr;
        if (!recv_header(s->client_fd, &hdr)) {
            atomic_store(&s->stop_requested, true);
            break;
        }
        uint32_t rem = hdr.payload_len;
        while (rem > 0) {
            uint32_t chunk = rem > sizeof(discard) ? sizeof(discard) : rem;
            if (!recv_all(s->client_fd, discard, chunk)) {
                atomic_store(&s->stop_requested, true);
                return NULL;
            }
            rem -= chunk;
        }
        if (hdr.type == AOURNAL_MSG_START) {
            if (s->stream && !atomic_load(&s->stream_active)) {
                aaudio_result_t r = AAudioStream_requestStart(s->stream);
                AournalAudioStatusMsg st = { r == AAUDIO_OK ? AOURNAL_AUDIO_OK : AOURNAL_AUDIO_ERR_UNAVAILABLE };
                send_msg(s->client_fd, AOURNAL_MSG_STATUS, s->stream_id, &st, sizeof(st));
                if (r == AAUDIO_OK) {
                    atomic_store(&s->stream_active, true);
                    if (!s->counting_as_recording) {
                        s->counting_as_recording = true;
                        inc_active_recording();
                    }
                }
            }
        } else if (hdr.type == AOURNAL_MSG_STOP || hdr.type == AOURNAL_MSG_ABORT || hdr.type == AOURNAL_MSG_CLOSE) {
            atomic_store(&s->stream_active, false);
            atomic_store(&s->stop_requested, true);
            if (s->stream) AAudioStream_requestStop(s->stream);
            break;
        }
    }
    return NULL;
}

static void handle_client_connection(int client_fd) {
    struct ucred cred;
    socklen_t cred_len = sizeof(cred);
    if (getsockopt(client_fd, SOL_SOCKET, SO_PEERCRED, &cred, &cred_len) != 0 || cred.uid != getuid()) {
        LOGW("Rejected unauthorized audio bridge peer (uid=%u, expected=%u)",
             (unsigned)cred.uid, (unsigned)getuid());
        close(client_fd);
        return;
    }

    /* Set modest send/recv socket timeouts so shutdown never hangs forever */
    struct timeval tv;
    tv.tv_sec = 0;
    tv.tv_usec = 250000;
    setsockopt(client_fd, SOL_SOCKET, SO_SNDTIMEO, &tv, sizeof(tv));

    AournalAudioHeader hdr;
    if (!recv_header(client_fd, &hdr) || hdr.type != AOURNAL_MSG_HELLO) {
        close(client_fd);
        return;
    }
    AournalAudioHello hello;
    if (hdr.payload_len != sizeof(hello) || !recv_all(client_fd, &hello, sizeof(hello))) {
        close(client_fd);
        return;
    }

    uint32_t in_ch = jni_resolve_input_channels();
    atomic_store(&g_input_channels, (int)in_ch);

    AournalAudioHelloAck ack;
    ack.version = AOURNAL_AUDIO_PROTOCOL_VERSION;
    ack.input_channels = in_ch;
    ack.output_channels = AOURNAL_AUDIO_DEFAULT_OUTPUT_CHANNELS;
    ack.default_sample_rate = AOURNAL_AUDIO_DEFAULT_SAMPLE_RATE;
    if (!send_msg(client_fd, AOURNAL_MSG_HELLO_ACK, 0, &ack, sizeof(ack))) {
        close(client_fd);
        return;
    }

    /* Wait for OPEN_STREAM (client may close immediately after HELLO during device enumeration) */
    if (!recv_header(client_fd, &hdr)) {
        close(client_fd);
        return;
    }
    if (hdr.type != AOURNAL_MSG_OPEN_STREAM || hdr.payload_len != sizeof(AournalAudioOpenStream)) {
        close(client_fd);
        return;
    }

    AournalAudioOpenStream open_req;
    if (!recv_all(client_fd, &open_req, sizeof(open_req))) {
        close(client_fd);
        return;
    }

    if ((open_req.direction != AOURNAL_AUDIO_DIR_INPUT && open_req.direction != AOURNAL_AUDIO_DIR_OUTPUT) ||
        open_req.channels < 1 || open_req.channels > 2 ||
        open_req.sample_rate_hz < 8000 || open_req.sample_rate_hz > 192000) {
        AournalAudioOpenAck oack = { AOURNAL_AUDIO_ERR_INVALID_PARAM, 0, 0 };
        send_msg(client_fd, AOURNAL_MSG_OPEN_ACK, hdr.stream_id, &oack, sizeof(oack));
        close(client_fd);
        return;
    }

    if (open_req.direction == AOURNAL_AUDIO_DIR_INPUT && !jni_check_record_permission()) {
        LOGW("RECORD_AUDIO permission not granted; denying capture stream");
        AournalAudioOpenAck oack = { AOURNAL_AUDIO_ERR_PERMISSION_DENIED, 0, 0 };
        send_msg(client_fd, AOURNAL_MSG_OPEN_ACK, hdr.stream_id, &oack, sizeof(oack));
        close(client_fd);
        return;
    }

    AudioSession* s = (AudioSession*)calloc(1, sizeof(AudioSession));
    if (!s) {
        close(client_fd);
        return;
    }
    s->client_fd = client_fd;
    s->stream_id = hdr.stream_id;
    s->direction = open_req.direction;
    s->client_channels = open_req.channels;
    s->client_rate = open_req.sample_rate_hz;
    s->frames_per_buf = open_req.frames_per_buf > 0 ? open_req.frames_per_buf : 64u;
    ring_init(&s->ring);

    if (!open_aaudio_stream(s)) {
        AournalAudioOpenAck oack = { AOURNAL_AUDIO_ERR_UNAVAILABLE, 0, 0 };
        send_msg(client_fd, AOURNAL_MSG_OPEN_ACK, hdr.stream_id, &oack, sizeof(oack));
        free(s);
        close(client_fd);
        return;
    }

    AournalAudioOpenAck oack = { AOURNAL_AUDIO_OK, s->client_rate, s->client_channels };
    if (!send_msg(client_fd, AOURNAL_MSG_OPEN_ACK, hdr.stream_id, &oack, sizeof(oack))) {
        close_aaudio_stream(s);
        free(s);
        close(client_fd);
        return;
    }

    if (s->direction == AOURNAL_AUDIO_DIR_OUTPUT) {
        /* Handle control + PCM writes on output_ctrl_thread directly */
        output_ctrl_thread(s);
    } else {
        /* Spawn control reader thread and pump captured PCM out to client socket */
        if (pthread_create(&s->ctrl_thread, NULL, input_ctrl_thread, s) == 0) {
            uint32_t read_frames = 512u;
            uint32_t max_dev_ch = 8u;
            uint32_t max_out_frames = (uint32_t)((double)read_frames * 6.0 + 64.0);
            float* dev_buf = (float*)malloc((size_t)read_frames * max_dev_ch * sizeof(float));
            float* ch_buf = (float*)malloc((size_t)read_frames * s->client_channels * sizeof(float));
            float* send_buf = (float*)malloc((size_t)max_out_frames * s->client_channels * sizeof(float));

            while (!atomic_load(&s->stop_requested) && atomic_load(&g_running)) {
                if (atomic_exchange(&s->needs_reopen, false)) {
                    close_aaudio_stream(s);
                    if (open_aaudio_stream(s) && s->stream && atomic_load(&s->stream_active)) {
                        AAudioStream_requestStart(s->stream);
                    }
                }
                if (!atomic_load(&s->stream_active) || s->dev_channels == 0 || s->dev_channels > max_dev_ch) {
                    usleep(5000);
                    continue;
                }
                uint32_t samples_wanted = read_frames * s->dev_channels;
                uint32_t got = ring_read(&s->ring, dev_buf, samples_wanted);
                uint32_t got_frames = got / s->dev_channels;
                if (got_frames == 0) {
                    usleep(2000);
                    continue;
                }
                convert_channels(dev_buf, got_frames, s->dev_channels, ch_buf, s->client_channels);
                uint32_t out_frames = resample_linear(
                    s, ch_buf, got_frames, s->dev_rate,
                    send_buf, max_out_frames, s->client_rate, s->client_channels
                );
                if (out_frames > 0) {
                    uint32_t bytes = out_frames * s->client_channels * (uint32_t)sizeof(float);
                    if (!send_msg(s->client_fd, AOURNAL_MSG_PCM_DATA, s->stream_id, send_buf, bytes)) {
                        atomic_store(&s->stop_requested, true);
                        break;
                    }
                }
            }

            free(dev_buf);
            free(ch_buf);
            free(send_buf);
            shutdown(client_fd, SHUT_RDWR);
            pthread_join(s->ctrl_thread, NULL);
        }
    }

    if (s->counting_as_recording) {
        s->counting_as_recording = false;
        dec_active_recording();
    }
    close_aaudio_stream(s);
    close(client_fd);
    free(s);
}

typedef struct ClientThreadArg {
    int fd;
} ClientThreadArg;

static void* client_thread_entry(void* arg) {
    ClientThreadArg* cta = (ClientThreadArg*)arg;
    int fd = cta->fd;
    free(cta);
    handle_client_connection(fd);
    return NULL;
}

static void* accept_loop(void* arg) {
    (void)arg;
    LOGI("Audio bridge accept loop started on %s", g_socket_path);
    while (atomic_load(&g_running)) {
        pthread_mutex_lock(&g_state_lock);
        int lfd = g_listen_fd;
        pthread_mutex_unlock(&g_state_lock);
        if (lfd < 0) break;

        int cfd = accept(lfd, NULL, NULL);
        if (cfd < 0) {
            if (errno == EINTR) continue;
            if (!atomic_load(&g_running)) break;
            LOGW("accept() error: %s", strerror(errno));
            usleep(10000);
            continue;
        }
        ClientThreadArg* cta = (ClientThreadArg*)malloc(sizeof(ClientThreadArg));
        if (!cta) {
            close(cfd);
            continue;
        }
        cta->fd = cfd;
        pthread_t th;
        pthread_attr_t attr;
        pthread_attr_init(&attr);
        pthread_attr_setdetachstate(&attr, PTHREAD_CREATE_DETACHED);
        if (pthread_create(&th, &attr, client_thread_entry, cta) != 0) {
            free(cta);
            close(cfd);
        }
        pthread_attr_destroy(&attr);
    }
    LOGI("Audio bridge accept loop exited");
    return NULL;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    (void)reserved;
    g_jvm = vm;
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean JNICALL
Java_dev_ilamparithi_aournalpp_runtime_AudioBridgeServer_nativeStartServer(
    JNIEnv* env,
    jobject thiz,
    jstring socketPath,
    jint inputChannels
) {
    if (!socketPath) return JNI_FALSE;
    const char* path = (*env)->GetStringUTFChars(env, socketPath, NULL);
    if (!path || strlen(path) >= sizeof(g_socket_path)) {
        if (path) (*env)->ReleaseStringUTFChars(env, socketPath, path);
        return JNI_FALSE;
    }

    pthread_mutex_lock(&g_state_lock);
    if (atomic_load(&g_running)) {
        (*env)->ReleaseStringUTFChars(env, socketPath, path);
        pthread_mutex_unlock(&g_state_lock);
        return JNI_TRUE;
    }

    if (g_server_obj) {
        (*env)->DeleteGlobalRef(env, g_server_obj);
        g_server_obj = NULL;
    }
    g_server_obj = (*env)->NewGlobalRef(env, thiz);
    jclass cls = (*env)->GetObjectClass(env, thiz);
    g_mid_check_perm = (*env)->GetMethodID(env, cls, "onCheckRecordPermission", "()Z");
    g_mid_rec_state = (*env)->GetMethodID(env, cls, "onRecordingStateChanged", "(Z)V");
    g_mid_resolve_input_device = (*env)->GetMethodID(env, cls, "onResolveInputDeviceId", "()I");
    g_mid_resolve_input_channels = (*env)->GetMethodID(env, cls, "onResolveInputChannels", "()I");

    atomic_store(&g_input_channels, (inputChannels == 2) ? 2 : 1);
    unlink(path);

    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) {
        LOGE("socket() failed: %s", strerror(errno));
        (*env)->ReleaseStringUTFChars(env, socketPath, path);
        pthread_mutex_unlock(&g_state_lock);
        return JNI_FALSE;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, path, sizeof(addr.sun_path) - 1);

    if (bind(fd, (struct sockaddr*)&addr, sizeof(addr)) != 0) {
        LOGE("bind(%s) failed: %s", path, strerror(errno));
        close(fd);
        (*env)->ReleaseStringUTFChars(env, socketPath, path);
        pthread_mutex_unlock(&g_state_lock);
        return JNI_FALSE;
    }
    chmod(path, 0700);

    if (listen(fd, 8) != 0) {
        LOGE("listen() failed: %s", strerror(errno));
        close(fd);
        unlink(path);
        (*env)->ReleaseStringUTFChars(env, socketPath, path);
        pthread_mutex_unlock(&g_state_lock);
        return JNI_FALSE;
    }

    strncpy(g_socket_path, path, sizeof(g_socket_path) - 1);
    g_listen_fd = fd;
    atomic_store(&g_running, true);
    (*env)->ReleaseStringUTFChars(env, socketPath, path);

    if (pthread_create(&g_accept_thread, NULL, accept_loop, NULL) != 0) {
        LOGE("pthread_create(accept_loop) failed");
        atomic_store(&g_running, false);
        close(g_listen_fd);
        g_listen_fd = -1;
        unlink(g_socket_path);
        pthread_mutex_unlock(&g_state_lock);
        return JNI_FALSE;
    }

    pthread_mutex_unlock(&g_state_lock);
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_dev_ilamparithi_aournalpp_runtime_AudioBridgeServer_nativeSetInputChannels(
    JNIEnv* env,
    jobject thiz,
    jint inputChannels
) {
    (void)env;
    (void)thiz;
    atomic_store(&g_input_channels, (inputChannels == 2) ? 2 : 1);
}

JNIEXPORT void JNICALL
Java_dev_ilamparithi_aournalpp_runtime_AudioBridgeServer_nativeStopServer(
    JNIEnv* env,
    jobject thiz
) {
    (void)env;
    (void)thiz;
    pthread_mutex_lock(&g_state_lock);
    if (!atomic_load(&g_running)) {
        pthread_mutex_unlock(&g_state_lock);
        return;
    }
    atomic_store(&g_running, false);
    int lfd = g_listen_fd;
    g_listen_fd = -1;
    char path_copy[sizeof(g_socket_path)];
    strncpy(path_copy, g_socket_path, sizeof(path_copy) - 1);
    path_copy[sizeof(path_copy) - 1] = '\0';
    pthread_mutex_unlock(&g_state_lock);

    if (lfd >= 0) {
        shutdown(lfd, SHUT_RDWR);
        close(lfd);
    }
    pthread_join(g_accept_thread, NULL);
    if (path_copy[0] != '\0') {
        unlink(path_copy);
    }
    atomic_store(&g_active_recordings, 0);
}
