#define _GNU_SOURCE
#include <errno.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <sys/socket.h>
#include <sys/time.h>
#include <sys/un.h>
#include <time.h>
#include <unistd.h>

#include "aournal_audio_protocol.h"

/* Standard PortAudio V19 ABI types and constants */
typedef int PaError;
typedef int PaDeviceIndex;
typedef int PaHostApiIndex;
typedef int PaHostApiTypeId;
typedef double PaTime;
typedef unsigned long PaSampleFormat;
typedef unsigned long PaStreamFlags;
typedef unsigned long PaStreamCallbackFlags;
typedef void PaStream;

#define paNoError                  0
#define paNotInitialized          -10000
#define paUnanticipatedHostError  -9999
#define paInvalidChannelCount     -9998
#define paInvalidSampleRate       -9997
#define paInvalidDevice           -9996
#define paInvalidFlag             -9995
#define paSampleFormatNotSupported -9994
#define paInsufficientMemory      -9992
#define paNullCallback            -9990
#define paHostApiNotFound         -9987
#define paDeviceUnavailable       -9985
#define paStreamIsStopped         -9983
#define paStreamIsNotStopped      -9982
#define paInternalError           -9986
#define paNoDevice                -1

#define paFloat32      ((PaSampleFormat)0x00000001)
#define paInt32        ((PaSampleFormat)0x00000002)
#define paInt24        ((PaSampleFormat)0x00000004)
#define paInt16        ((PaSampleFormat)0x00000008)
#define paInt8         ((PaSampleFormat)0x00000010)
#define paUInt8        ((PaSampleFormat)0x00000020)
#define paNonInterleaved ((PaSampleFormat)0x80000000)

#define paContinue 0
#define paComplete 1
#define paAbort    2

#define paDirectSound 1 /* Placeholder HostApiTypeId enum slot */

typedef struct PaStreamCallbackTimeInfo {
    PaTime inputBufferAdcTime;
    PaTime currentTime;
    PaTime outputBufferDacTime;
} PaStreamCallbackTimeInfo;

typedef int PaStreamCallback(
    const void *input,
    void *output,
    unsigned long frameCount,
    const PaStreamCallbackTimeInfo *timeInfo,
    PaStreamCallbackFlags statusFlags,
    void *userData
);
typedef void PaStreamFinishedCallback(void *userData);

typedef struct PaStreamParameters {
    PaDeviceIndex device;
    int channelCount;
    PaSampleFormat sampleFormat;
    PaTime suggestedLatency;
    void *hostApiSpecificStreamInfo;
} PaStreamParameters;

typedef struct PaVersionInfo {
    int versionMajor;
    int versionMinor;
    int versionSubMinor;
    const char *versionControlRevision;
    const char *versionText;
} PaVersionInfo;

typedef struct PaHostErrorInfo {
    PaHostApiTypeId hostApiType;
    long errorCode;
    const char *errorText;
} PaHostErrorInfo;

typedef struct PaDeviceInfo {
    int structVersion;
    const char *name;
    PaHostApiIndex hostApi;
    int maxInputChannels;
    int maxOutputChannels;
    PaTime defaultLowInputLatency;
    PaTime defaultLowOutputLatency;
    PaTime defaultHighInputLatency;
    PaTime defaultHighOutputLatency;
    double defaultSampleRate;
} PaDeviceInfo;

typedef struct PaHostApiInfo {
    int structVersion;
    PaHostApiTypeId type;
    const char *name;
    int deviceCount;
    PaDeviceIndex defaultInputDevice;
    PaDeviceIndex defaultOutputDevice;
} PaHostApiInfo;

typedef struct PaStreamInfo {
    int structVersion;
    PaTime inputLatency;
    PaTime outputLatency;
    double sampleRate;
} PaStreamInfo;

/* Internal bridge stream state */
typedef struct BridgeStream {
    int sock_fd;
    uint32_t stream_id;
    uint32_t direction;       /* AOURNAL_AUDIO_DIR_INPUT or OUTPUT */
    int channels;
    double sample_rate;
    unsigned long frames_per_buf;
    PaStreamCallback *callback;
    void *user_data;
    PaStreamFinishedCallback *finished_callback;
    PaStreamInfo info;

    pthread_t thread;
    pthread_mutex_t send_lock;
    bool thread_started;
    atomic_bool active;
    atomic_bool stopped;
    atomic_bool abort_flag;
    double start_time;
} BridgeStream;

static PaVersionInfo g_version_info = {
    19, 7, 0, "19.7.0", "PortAudio V19.7.0 (Aournal++ AAudio Bridge)"
};

static PaHostErrorInfo g_last_host_error = { 0, 0, "No error" };
static pthread_mutex_t g_init_lock = PTHREAD_MUTEX_INITIALIZER;
static int g_init_count = 0;
static atomic_uint g_next_stream_id = 1u;

static PaHostApiInfo g_host_api_info = {
    1,
    13, /* paInDevelopment / custom bridge id */
    "Android AAudio Bridge",
    1,
    0,
    0
};

static PaDeviceInfo g_device_info = {
    2,
    "Android Audio (AAudio)",
    0,
    (int)AOURNAL_AUDIO_DEFAULT_INPUT_CHANNELS,
    (int)AOURNAL_AUDIO_DEFAULT_OUTPUT_CHANNELS,
    0.020,
    0.020,
    0.080,
    0.080,
    (double)AOURNAL_AUDIO_DEFAULT_SAMPLE_RATE
};

static void set_host_error(long code, const char *text) {
    g_last_host_error.hostApiType = g_host_api_info.type;
    g_last_host_error.errorCode = code;
    g_last_host_error.errorText = text ? text : "Unknown error";
}

static double monotonic_sec(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec * 1e-9;
}

static void sleep_until_sec(double target_sec, const atomic_bool *abort_flag) {
    while (!atomic_load(abort_flag)) {
        double rem = target_sec - monotonic_sec();
        if (rem <= 0.0) break;
        if (rem > 0.005) rem = 0.005; /* Stay responsive to stop/abort */
        struct timespec ts;
        ts.tv_sec = (time_t)rem;
        ts.tv_nsec = (long)((rem - (double)ts.tv_sec) * 1e9);
        if (ts.tv_nsec < 0) ts.tv_nsec = 0;
        nanosleep(&ts, NULL);
    }
}

static bool send_all(int fd, const void *buf, size_t len) {
    const uint8_t *p = (const uint8_t *)buf;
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

static bool recv_all(int fd, void *buf, size_t len) {
    uint8_t *p = (uint8_t *)buf;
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

static bool send_msg(int fd, uint16_t type, uint32_t stream_id, const void *payload, uint32_t len) {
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

static bool stream_send_msg(BridgeStream *s, uint16_t type, const void *payload, uint32_t len) {
    pthread_mutex_lock(&s->send_lock);
    bool ok = (s->sock_fd >= 0) && send_msg(s->sock_fd, type, s->stream_id, payload, len);
    pthread_mutex_unlock(&s->send_lock);
    return ok;
}

static bool recv_header(int fd, AournalAudioHeader *hdr) {
    if (!recv_all(fd, hdr, sizeof(*hdr))) return false;
    if (hdr->magic != AOURNAL_AUDIO_MAGIC) return false;
    if (hdr->payload_len > AOURNAL_AUDIO_MAX_PAYLOAD_BYTES) return false;
    return true;
}

static int connect_bridge_socket(AournalAudioHelloAck *ack_out) {
    const char *sock_path = getenv("AOURNAL_AUDIO_SOCKET");
    if (!sock_path || sock_path[0] == '\0' || strlen(sock_path) >= sizeof(((struct sockaddr_un *)0)->sun_path)) {
        set_host_error(ENOENT, "AOURNAL_AUDIO_SOCKET is not configured");
        return -1;
    }

    int fd = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (fd < 0) {
        set_host_error(errno, "Failed to create audio bridge socket");
        return -1;
    }

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    strncpy(addr.sun_path, sock_path, sizeof(addr.sun_path) - 1);

    if (connect(fd, (struct sockaddr *)&addr, sizeof(addr)) != 0) {
        set_host_error(errno, "Failed to connect to Android audio bridge");
        close(fd);
        return -1;
    }

    AournalAudioHello hello = { AOURNAL_AUDIO_PROTOCOL_VERSION };
    if (!send_msg(fd, AOURNAL_MSG_HELLO, 0, &hello, sizeof(hello))) {
        set_host_error(EIO, "Failed to send audio bridge handshake");
        close(fd);
        return -1;
    }

    AournalAudioHeader hdr;
    AournalAudioHelloAck ack;
    if (!recv_header(fd, &hdr) || hdr.type != AOURNAL_MSG_HELLO_ACK || hdr.payload_len != sizeof(ack) ||
        !recv_all(fd, &ack, sizeof(ack))) {
        set_host_error(EPROTO, "Invalid audio bridge handshake response");
        close(fd);
        return -1;
    }

    if (ack_out) *ack_out = ack;
    return fd;
}

static void refresh_device_capabilities_from_env_or_bridge(void) {
    /* Fast path: read configured input channels from environment first */
    const char *ch_env = getenv("AOURNAL_AUDIO_INPUT_CHANNELS");
    if (ch_env && ch_env[0] != '\0') {
        int ch = atoi(ch_env);
        g_device_info.maxInputChannels = (ch == 2) ? 2 : 1;
    }
    AournalAudioHelloAck ack;
    int fd = connect_bridge_socket(&ack);
    if (fd >= 0) {
        g_device_info.maxInputChannels = (ack.input_channels == 2) ? 2 : 1;
        g_device_info.maxOutputChannels = (ack.output_channels >= 1) ? (int)ack.output_channels : 2;
        if (ack.default_sample_rate >= 8000) {
            g_device_info.defaultSampleRate = (double)ack.default_sample_rate;
        }
        close(fd);
    }
}

static void *input_pump_thread(void *arg) {
    BridgeStream *s = (BridgeStream *)arg;
    size_t frame_bytes = (size_t)s->channels * sizeof(float);
    size_t cb_frames = s->frames_per_buf > 0 ? s->frames_per_buf : 64u;
    size_t cb_bytes = cb_frames * frame_bytes;

    uint8_t *recv_buf = (uint8_t *)malloc(AOURNAL_AUDIO_MAX_PAYLOAD_BYTES);
    uint8_t *acc_buf = (uint8_t *)malloc(cb_bytes * 2u);
    size_t acc_len = 0;

    if (!recv_buf || !acc_buf) {
        free(recv_buf);
        free(acc_buf);
        atomic_store(&s->active, false);
        atomic_store(&s->stopped, true);
        return NULL;
    }

    while (!atomic_load(&s->abort_flag)) {
        AournalAudioHeader hdr;
        if (!recv_header(s->sock_fd, &hdr)) {
            break;
        }
        if (hdr.type == AOURNAL_MSG_PCM_DATA) {
            if (!recv_all(s->sock_fd, recv_buf, hdr.payload_len)) {
                break;
            }
            size_t offset = 0;
            while (offset < hdr.payload_len && !atomic_load(&s->abort_flag)) {
                size_t copy = hdr.payload_len - offset;
                size_t need = cb_bytes - acc_len;
                if (copy > need) copy = need;
                memcpy(acc_buf + acc_len, recv_buf + offset, copy);
                acc_len += copy;
                offset += copy;

                if (acc_len == cb_bytes) {
                    PaStreamCallbackTimeInfo ti;
                    double now = monotonic_sec() - s->start_time;
                    ti.inputBufferAdcTime = now;
                    ti.currentTime = now;
                    ti.outputBufferDacTime = 0.0;
                    int cb_res = s->callback(acc_buf, NULL, (unsigned long)cb_frames, &ti, 0, s->user_data);
                    acc_len = 0;
                    if (cb_res != paContinue) {
                        atomic_store(&s->abort_flag, true);
                        stream_send_msg(s, AOURNAL_MSG_STOP, NULL, 0);
                        break;
                    }
                }
            }
        } else {
            if (hdr.payload_len > 0) {
                if (!recv_all(s->sock_fd, recv_buf, hdr.payload_len)) break;
            }
            if (hdr.type == AOURNAL_MSG_STATUS && hdr.payload_len == sizeof(AournalAudioStatusMsg)) {
                AournalAudioStatusMsg st;
                memcpy(&st, recv_buf, sizeof(st));
                if (st.status != AOURNAL_AUDIO_OK) {
                    set_host_error(st.status, "Audio host reported stream error");
                    break;
                }
            }
        }
    }

    free(recv_buf);
    free(acc_buf);
    atomic_store(&s->active, false);
    atomic_store(&s->stopped, true);
    if (s->finished_callback) {
        s->finished_callback(s->user_data);
    }
    return NULL;
}

static void *output_pump_thread(void *arg) {
    BridgeStream *s = (BridgeStream *)arg;
    size_t frame_bytes = (size_t)s->channels * sizeof(float);
    size_t cb_frames = s->frames_per_buf > 0 ? s->frames_per_buf : 64u;
    /* Keep callback batches tight (~512 frames = ~11.6ms @ 44.1kHz) for smooth pacing */
    size_t batch_slices = 512u / cb_frames;
    if (batch_slices == 0u) batch_slices = 1u;
    size_t batch_frames = cb_frames * batch_slices;
    size_t batch_bytes = batch_frames * frame_bytes;
    uint8_t *batch_buf = (uint8_t *)malloc(batch_bytes);
    uint8_t discard_buf[2048];
    if (!batch_buf) {
        atomic_store(&s->active, false);
        atomic_store(&s->stopped, true);
        return NULL;
    }

    double sample_rate = s->sample_rate > 0.0 ? s->sample_rate : (double)AOURNAL_AUDIO_DEFAULT_SAMPLE_RATE;
    uint64_t prefill_frames = (uint64_t)(sample_rate * (double)AOURNAL_AUDIO_OUTPUT_PREFILL_MS / 1000.0);
    uint64_t credit_frames = 0u;
    uint64_t sent_frames = 0u;
    double next_deadline = monotonic_sec();

    bool ended = false;
    while (!atomic_load(&s->abort_flag) && !ended) {
        /* 1. Wait for host-granted credit (ties long-term rate to actual AAudio DAC clock) */
        while (credit_frames < batch_frames && !atomic_load(&s->abort_flag)) {
            AournalAudioHeader hdr;
            if (!recv_header(s->sock_fd, &hdr)) {
                atomic_store(&s->abort_flag, true);
                break;
            }
            if (hdr.type == AOURNAL_MSG_OUTPUT_CREDIT && hdr.payload_len == sizeof(AournalAudioCreditMsg)) {
                AournalAudioCreditMsg credit;
                if (!recv_all(s->sock_fd, &credit, sizeof(credit))) {
                    atomic_store(&s->abort_flag, true);
                    break;
                }
                credit_frames += credit.frames;
            } else if (hdr.type == AOURNAL_MSG_STATUS && hdr.payload_len == sizeof(AournalAudioStatusMsg)) {
                AournalAudioStatusMsg st;
                if (!recv_all(s->sock_fd, &st, sizeof(st))) {
                    atomic_store(&s->abort_flag, true);
                    break;
                }
                if (st.status != AOURNAL_AUDIO_OK) {
                    set_host_error(st.status, "Audio host reported output stream error");
                    atomic_store(&s->abort_flag, true);
                    break;
                }
            } else {
                uint32_t rem = hdr.payload_len;
                while (rem > 0u) {
                    uint32_t chunk = rem > sizeof(discard_buf) ? (uint32_t)sizeof(discard_buf) : rem;
                    if (!recv_all(s->sock_fd, discard_buf, chunk)) {
                        atomic_store(&s->abort_flag, true);
                        break;
                    }
                    rem -= chunk;
                }
            }
        }
        if (atomic_load(&s->abort_flag)) break;

        /* 2. Pace callback invocations smoothly so Xournal++'s VorbisProducer is never burst-drained */
        double now = monotonic_sec();
        if (now < next_deadline) {
            sleep_until_sec(next_deadline, &s->abort_flag);
            if (atomic_load(&s->abort_flag)) break;
        } else if (now - next_deadline > 0.050) {
            /* Clamp after stall so we don't fire a burst of callbacks to catch up */
            next_deadline = now;
        }

        size_t filled_bytes = 0;
        for (size_t i = 0; i < batch_slices && !atomic_load(&s->abort_flag); ++i) {
            uint8_t *slot = batch_buf + filled_bytes;
            PaStreamCallbackTimeInfo ti;
            double rel_now = monotonic_sec() - s->start_time;
            ti.inputBufferAdcTime = 0.0;
            ti.currentTime = rel_now;
            ti.outputBufferDacTime = rel_now + s->info.outputLatency;

            int cb_res = s->callback(NULL, slot, (unsigned long)cb_frames, &ti, 0, s->user_data);
            filled_bytes += cb_frames * frame_bytes;

            if (cb_res == paComplete) {
                ended = true;
                break;
            } else if (cb_res == paAbort) {
                atomic_store(&s->abort_flag, true);
                ended = true;
                break;
            }
        }

        if (filled_bytes > 0 && !atomic_load(&s->abort_flag)) {
            if (!stream_send_msg(s, AOURNAL_MSG_PCM_DATA, batch_buf, (uint32_t)filled_bytes)) {
                break;
            }
            size_t produced_frames = filled_bytes / frame_bytes;
            if (produced_frames <= credit_frames) {
                credit_frames -= produced_frames;
            } else {
                credit_frames = 0u;
            }
            sent_frames += produced_frames;

            double batch_dur = (double)produced_frames / sample_rate;
            /* Fill initial prefill smoothly at ~2x real-time, then cruise slightly under 1x
               so host credit remains the authoritative drift-free rate limiter. */
            double step_scale = (sent_frames < prefill_frames) ? 0.50 : 0.92;
            next_deadline += batch_dur * step_scale;
        }
    }

    if (ended && !atomic_load(&s->abort_flag)) {
        stream_send_msg(s, AOURNAL_MSG_STREAM_ENDED, NULL, 0);
    }

    free(batch_buf);
    atomic_store(&s->active, false);
    atomic_store(&s->stopped, true);
    if (s->finished_callback) {
        s->finished_callback(s->user_data);
    }
    return NULL;
}

/* Public PortAudio C API */
PaError Pa_Initialize(void) {
    pthread_mutex_lock(&g_init_lock);
    if (g_init_count == 0) {
        refresh_device_capabilities_from_env_or_bridge();
    }
    g_init_count++;
    pthread_mutex_unlock(&g_init_lock);
    return paNoError;
}

PaError Pa_Terminate(void) {
    pthread_mutex_lock(&g_init_lock);
    if (g_init_count > 0) g_init_count--;
    pthread_mutex_unlock(&g_init_lock);
    return paNoError;
}

int Pa_GetVersion(void) { return 190700; }
const char *Pa_GetVersionText(void) { return g_version_info.versionText; }
const PaVersionInfo *Pa_GetVersionInfo(void) { return &g_version_info; }

const char *Pa_GetErrorText(PaError errorCode) {
    switch (errorCode) {
        case paNoError:                  return "Success";
        case paNotInitialized:           return "PortAudio not initialized";
        case paUnanticipatedHostError:   return "Unanticipated host error";
        case paInvalidChannelCount:      return "Invalid number of channels";
        case paInvalidSampleRate:        return "Invalid sample rate";
        case paInvalidDevice:            return "Invalid device";
        case paInvalidFlag:              return "Invalid flag";
        case paSampleFormatNotSupported: return "Sample format not supported";
        case paInsufficientMemory:       return "Insufficient memory";
        case paNullCallback:             return "No callback specified";
        case paHostApiNotFound:          return "Host API not found";
        case paDeviceUnavailable:        return "Device unavailable";
        case paStreamIsStopped:          return "Stream is stopped";
        case paStreamIsNotStopped:       return "Stream is not stopped";
        default:                         return "Audio error";
    }
}

const PaHostErrorInfo *Pa_GetLastHostErrorInfo(void) { return &g_last_host_error; }

PaHostApiIndex Pa_GetHostApiCount(void) { return 1; }
PaHostApiIndex Pa_GetDefaultHostApi(void) { return 0; }

const PaHostApiInfo *Pa_GetHostApiInfo(PaHostApiIndex hostApi) {
    return (hostApi == 0) ? &g_host_api_info : NULL;
}

PaHostApiIndex Pa_HostApiTypeIdToHostApiIndex(PaHostApiTypeId type) {
    return (type == g_host_api_info.type) ? 0 : paHostApiNotFound;
}

PaDeviceIndex Pa_HostApiDeviceIndexToDeviceIndex(PaHostApiIndex hostApi, int hostApiDeviceIndex) {
    return (hostApi == 0 && hostApiDeviceIndex == 0) ? 0 : paNoDevice;
}

PaDeviceIndex Pa_GetDeviceCount(void) { return 1; }
PaDeviceIndex Pa_GetDefaultInputDevice(void) { return 0; }
PaDeviceIndex Pa_GetDefaultOutputDevice(void) { return 0; }

const PaDeviceInfo *Pa_GetDeviceInfo(PaDeviceIndex device) {
    if (device != 0) return NULL;
    const char *ch_env = getenv("AOURNAL_AUDIO_INPUT_CHANNELS");
    if (ch_env && ch_env[0] != '\0') {
        int ch = atoi(ch_env);
        g_device_info.maxInputChannels = (ch == 2) ? 2 : 1;
    }
    return &g_device_info;
}

PaError Pa_IsFormatSupported(
    const PaStreamParameters *inputParameters,
    const PaStreamParameters *outputParameters,
    double sampleRate
) {
    if (sampleRate < 8000.0 || sampleRate > 192000.0) return paInvalidSampleRate;
    if (inputParameters) {
        if (inputParameters->device != 0) return paInvalidDevice;
        if (inputParameters->channelCount < 1 || inputParameters->channelCount > 2) return paInvalidChannelCount;
        if ((inputParameters->sampleFormat & ~paNonInterleaved) != paFloat32) return paSampleFormatNotSupported;
    }
    if (outputParameters) {
        if (outputParameters->device != 0) return paInvalidDevice;
        if (outputParameters->channelCount < 1 || outputParameters->channelCount > 2) return paInvalidChannelCount;
        if ((outputParameters->sampleFormat & ~paNonInterleaved) != paFloat32) return paSampleFormatNotSupported;
    }
    return paNoError;
}

PaError Pa_OpenStream(
    PaStream **stream,
    const PaStreamParameters *inputParameters,
    const PaStreamParameters *outputParameters,
    double sampleRate,
    unsigned long framesPerBuffer,
    PaStreamFlags streamFlags,
    PaStreamCallback *streamCallback,
    void *userData
) {
    (void)streamFlags;
    if (!stream) return paInternalError;
    *stream = NULL;
    if (!streamCallback) return paNullCallback;

    bool has_in = (inputParameters != NULL);
    bool has_out = (outputParameters != NULL);
    if (has_in == has_out) {
        /* Xournal++ opens strictly half-duplex streams (record OR playback) */
        return paInvalidDevice;
    }

    const PaStreamParameters *p = has_in ? inputParameters : outputParameters;
    if (p->device != 0) return paInvalidDevice;
    if (p->channelCount < 1 || p->channelCount > 2) return paInvalidChannelCount;
    if ((p->sampleFormat & ~paNonInterleaved) != paFloat32) return paSampleFormatNotSupported;
    if (sampleRate < 8000.0 || sampleRate > 192000.0) return paInvalidSampleRate;

    AournalAudioHelloAck hello_ack;
    int fd = connect_bridge_socket(&hello_ack);
    if (fd < 0) {
        return paDeviceUnavailable;
    }

    uint32_t sid = atomic_fetch_add(&g_next_stream_id, 1u);
    AournalAudioOpenStream req;
    req.direction = has_in ? AOURNAL_AUDIO_DIR_INPUT : AOURNAL_AUDIO_DIR_OUTPUT;
    req.channels = (uint32_t)p->channelCount;
    req.frames_per_buf = (uint32_t)(framesPerBuffer > 0 ? framesPerBuffer : 64ul);
    req.sample_rate_hz = (uint32_t)(sampleRate + 0.5);

    if (!send_msg(fd, AOURNAL_MSG_OPEN_STREAM, sid, &req, sizeof(req))) {
        close(fd);
        set_host_error(EIO, "Failed to send OPEN_STREAM to audio bridge");
        return paUnanticipatedHostError;
    }

    AournalAudioHeader hdr;
    AournalAudioOpenAck ack;
    if (!recv_header(fd, &hdr) || hdr.type != AOURNAL_MSG_OPEN_ACK || hdr.payload_len != sizeof(ack) ||
        !recv_all(fd, &ack, sizeof(ack))) {
        close(fd);
        set_host_error(EPROTO, "Invalid OPEN_ACK from audio bridge");
        return paUnanticipatedHostError;
    }

    if (ack.status != AOURNAL_AUDIO_OK) {
        close(fd);
        if (ack.status == AOURNAL_AUDIO_ERR_PERMISSION_DENIED) {
            set_host_error(EACCES, "Microphone permission denied");
            return paDeviceUnavailable;
        }
        set_host_error(ack.status, "Failed to open Android AAudio stream");
        return paDeviceUnavailable;
    }

    BridgeStream *s = (BridgeStream *)calloc(1, sizeof(BridgeStream));
    if (!s) {
        close(fd);
        return paInsufficientMemory;
    }
    s->sock_fd = fd;
    s->stream_id = sid;
    s->direction = req.direction;
    s->channels = p->channelCount;
    s->sample_rate = (double)ack.actual_sample_rate;
    s->frames_per_buf = req.frames_per_buf;
    s->callback = streamCallback;
    s->user_data = userData;
    s->info.structVersion = 1;
    s->info.inputLatency = has_in ? 0.020 : 0.0;
    s->info.outputLatency = has_out ? ((double)AOURNAL_AUDIO_OUTPUT_TARGET_MS / 1000.0) : 0.0;
    s->info.sampleRate = s->sample_rate;
    pthread_mutex_init(&s->send_lock, NULL);
    atomic_store(&s->active, false);
    atomic_store(&s->stopped, true);
    atomic_store(&s->abort_flag, false);

    *stream = s;
    return paNoError;
}

PaError Pa_OpenDefaultStream(
    PaStream **stream,
    int numInputChannels,
    int numOutputChannels,
    PaSampleFormat sampleFormat,
    double sampleRate,
    unsigned long framesPerBuffer,
    PaStreamCallback *streamCallback,
    void *userData
) {
    PaStreamParameters in_p, out_p;
    PaStreamParameters *in_ptr = NULL;
    PaStreamParameters *out_ptr = NULL;

    if (numInputChannels > 0) {
        in_p.device = 0;
        in_p.channelCount = numInputChannels;
        in_p.sampleFormat = sampleFormat;
        in_p.suggestedLatency = 0.020;
        in_p.hostApiSpecificStreamInfo = NULL;
        in_ptr = &in_p;
    }
    if (numOutputChannels > 0) {
        out_p.device = 0;
        out_p.channelCount = numOutputChannels;
        out_p.sampleFormat = sampleFormat;
        out_p.suggestedLatency = 0.020;
        out_p.hostApiSpecificStreamInfo = NULL;
        out_ptr = &out_p;
    }
    return Pa_OpenStream(stream, in_ptr, out_ptr, sampleRate, framesPerBuffer, 0, streamCallback, userData);
}

PaError Pa_StartStream(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    if (!s) return paInvalidDevice;
    if (atomic_load(&s->active)) return paStreamIsNotStopped;

    if (!send_msg(s->sock_fd, AOURNAL_MSG_START, s->stream_id, NULL, 0)) {
        set_host_error(EIO, "Failed to send START to audio bridge");
        return paUnanticipatedHostError;
    }

    AournalAudioHeader hdr;
    AournalAudioStatusMsg st;
    if (!recv_header(s->sock_fd, &hdr) || hdr.type != AOURNAL_MSG_STATUS || hdr.payload_len != sizeof(st) ||
        !recv_all(s->sock_fd, &st, sizeof(st))) {
        set_host_error(EPROTO, "Invalid START response from audio bridge");
        return paUnanticipatedHostError;
    }
    if (st.status != AOURNAL_AUDIO_OK) {
        set_host_error(st.status, "Audio host failed to start stream");
        return paDeviceUnavailable;
    }

    s->start_time = monotonic_sec();
    atomic_store(&s->abort_flag, false);
    atomic_store(&s->stopped, false);
    atomic_store(&s->active, true);

    void *(*fn)(void *) = (s->direction == AOURNAL_AUDIO_DIR_INPUT) ? input_pump_thread : output_pump_thread;
    if (pthread_create(&s->thread, NULL, fn, s) != 0) {
        atomic_store(&s->active, false);
        atomic_store(&s->stopped, true);
        return paInternalError;
    }
    s->thread_started = true;
    return paNoError;
}

static PaError stop_stream_internal(PaStream *stream, bool is_abort) {
    BridgeStream *s = (BridgeStream *)stream;
    if (!s) return paInvalidDevice;
    if (!s->thread_started && atomic_load(&s->stopped)) {
        return paNoError;
    }

    atomic_store(&s->abort_flag, true);
    if (s->sock_fd >= 0) {
        stream_send_msg(s, is_abort ? AOURNAL_MSG_ABORT : AOURNAL_MSG_STOP, NULL, 0);
        shutdown(s->sock_fd, SHUT_RD);
    }
    if (s->thread_started) {
        pthread_join(s->thread, NULL);
        s->thread_started = false;
    }
    atomic_store(&s->active, false);
    atomic_store(&s->stopped, true);
    return paNoError;
}

PaError Pa_StopStream(PaStream *stream) { return stop_stream_internal(stream, false); }
PaError Pa_AbortStream(PaStream *stream) { return stop_stream_internal(stream, true); }

PaError Pa_CloseStream(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    if (!s) return paInvalidDevice;
    stop_stream_internal(s, true);
    if (s->sock_fd >= 0) {
        stream_send_msg(s, AOURNAL_MSG_CLOSE, NULL, 0);
        close(s->sock_fd);
        s->sock_fd = -1;
    }
    pthread_mutex_destroy(&s->send_lock);
    free(s);
    return paNoError;
}

PaError Pa_SetStreamFinishedCallback(PaStream *stream, PaStreamFinishedCallback *streamFinishedCallback) {
    BridgeStream *s = (BridgeStream *)stream;
    if (!s) return paInvalidDevice;
    s->finished_callback = streamFinishedCallback;
    return paNoError;
}

PaError Pa_IsStreamStopped(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    return s ? (atomic_load(&s->stopped) ? 1 : 0) : 1;
}

PaError Pa_IsStreamActive(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    return s ? (atomic_load(&s->active) ? 1 : 0) : 0;
}

const PaStreamInfo *Pa_GetStreamInfo(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    return s ? &s->info : NULL;
}

PaTime Pa_GetStreamTime(PaStream *stream) {
    BridgeStream *s = (BridgeStream *)stream;
    if (!s || atomic_load(&s->stopped)) return 0.0;
    return monotonic_sec() - s->start_time;
}

double Pa_GetStreamCpuLoad(PaStream *stream) {
    (void)stream;
    return 0.0;
}

PaError Pa_ReadStream(PaStream *stream, void *buffer, unsigned long frames) {
    (void)stream; (void)buffer; (void)frames;
    return paNotInitialized;
}

PaError Pa_WriteStream(PaStream *stream, const void *buffer, unsigned long frames) {
    (void)stream; (void)buffer; (void)frames;
    return paNotInitialized;
}

signed long Pa_GetStreamReadAvailable(PaStream *stream) {
    (void)stream;
    return 0;
}

signed long Pa_GetStreamWriteAvailable(PaStream *stream) {
    (void)stream;
    return 0;
}

PaError Pa_GetSampleSize(PaSampleFormat format) {
    switch (format & ~paNonInterleaved) {
        case paFloat32: return 4;
        case paInt32:   return 4;
        case paInt24:   return 3;
        case paInt16:   return 2;
        case paInt8:    return 1;
        case paUInt8:   return 1;
        default:        return paSampleFormatNotSupported;
    }
}

void Pa_Sleep(long msec) {
    if (msec <= 0) return;
    struct timespec ts;
    ts.tv_sec = msec / 1000;
    ts.tv_nsec = (msec % 1000) * 1000000L;
    nanosleep(&ts, NULL);
}
