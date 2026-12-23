#ifndef AOURNAL_AUDIO_PROTOCOL_H
#define AOURNAL_AUDIO_PROTOCOL_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

#define AOURNAL_AUDIO_MAGIC 0x41554431u /* "AUD1" */
#define AOURNAL_AUDIO_PROTOCOL_VERSION 1u

#define AOURNAL_AUDIO_DIR_INPUT  1u
#define AOURNAL_AUDIO_DIR_OUTPUT 2u

#define AOURNAL_AUDIO_DEFAULT_SAMPLE_RATE 48000u
#define AOURNAL_AUDIO_DEFAULT_INPUT_CHANNELS 1u
#define AOURNAL_AUDIO_DEFAULT_OUTPUT_CHANNELS 2u
#define AOURNAL_AUDIO_MAX_PAYLOAD_BYTES (128u * 1024u)
#define AOURNAL_AUDIO_OUTPUT_TARGET_MS 160u
#define AOURNAL_AUDIO_OUTPUT_PREFILL_MS 60u

typedef enum AournalAudioMsgType {
    AOURNAL_MSG_HELLO        = 1,
    AOURNAL_MSG_HELLO_ACK    = 2,
    AOURNAL_MSG_OPEN_STREAM  = 3,
    AOURNAL_MSG_OPEN_ACK     = 4,
    AOURNAL_MSG_START        = 5,
    AOURNAL_MSG_STOP         = 6,
    AOURNAL_MSG_ABORT        = 7,
    AOURNAL_MSG_CLOSE        = 8,
    AOURNAL_MSG_STATUS       = 9,
    AOURNAL_MSG_PCM_DATA      = 10,
    AOURNAL_MSG_STREAM_ENDED  = 11,
    AOURNAL_MSG_OUTPUT_CREDIT = 12
} AournalAudioMsgType;

typedef enum AournalAudioStatus {
    AOURNAL_AUDIO_OK                    = 0,
    AOURNAL_AUDIO_ERR_GENERAL           = -1,
    AOURNAL_AUDIO_ERR_PERMISSION_DENIED = -2,
    AOURNAL_AUDIO_ERR_INVALID_PARAM     = -3,
    AOURNAL_AUDIO_ERR_UNAVAILABLE       = -4,
    AOURNAL_AUDIO_ERR_DISCONNECTED      = -5
} AournalAudioStatus;

typedef struct __attribute__((packed)) AournalAudioHeader {
    uint32_t magic;
    uint16_t type;
    uint16_t flags;
    uint32_t payload_len;
    uint32_t stream_id;
} AournalAudioHeader;

typedef struct __attribute__((packed)) AournalAudioHello {
    uint32_t version;
} AournalAudioHello;

typedef struct __attribute__((packed)) AournalAudioHelloAck {
    uint32_t version;
    uint32_t input_channels;
    uint32_t output_channels;
    uint32_t default_sample_rate;
} AournalAudioHelloAck;

typedef struct __attribute__((packed)) AournalAudioOpenStream {
    uint32_t direction;       /* AOURNAL_AUDIO_DIR_INPUT or OUTPUT */
    uint32_t channels;        /* 1 or 2 */
    uint32_t frames_per_buf;  /* Requested callback chunk size */
    uint32_t sample_rate_hz;  /* Requested sample rate */
} AournalAudioOpenStream;

typedef struct __attribute__((packed)) AournalAudioOpenAck {
    int32_t status;
    uint32_t actual_sample_rate;
    uint32_t actual_channels;
} AournalAudioOpenAck;

typedef struct __attribute__((packed)) AournalAudioStatusMsg {
    int32_t status;
} AournalAudioStatusMsg;

typedef struct __attribute__((packed)) AournalAudioCreditMsg {
    uint32_t frames; /* Additional output frames (in client sample rate) the client may send */
} AournalAudioCreditMsg;

#ifdef __cplusplus
}
#endif

#endif /* AOURNAL_AUDIO_PROTOCOL_H */
