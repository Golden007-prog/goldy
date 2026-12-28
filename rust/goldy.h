#ifndef GOLDY_H
#define GOLDY_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
/* A local, non-biometric signal check. PCM is 16 kHz, signed mono, at most
 * nine seconds. The input is zeroed before returning for valid lengths. */
int32_t goldy_microphone_check(int16_t *pcm, size_t count);
uint8_t *goldy_alloc(size_t size);
void goldy_free(uint8_t *bytes, size_t size);
size_t goldy_dispatch(const uint8_t *input, size_t length, uint8_t *output, size_t capacity);
#ifdef __cplusplus
}
#endif
#endif
