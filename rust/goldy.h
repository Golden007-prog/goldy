#ifndef GOLDY_H
#define GOLDY_H
#include <stddef.h>
#include <stdint.h>
#ifdef __cplusplus
extern "C" {
#endif
uint8_t *goldy_alloc(size_t size);
void goldy_free(uint8_t *bytes, size_t size);
size_t goldy_dispatch(const uint8_t *input, size_t length, uint8_t *output, size_t capacity);
#ifdef __cplusplus
}
#endif
#endif
