/*
 * Minimal SparkBoxCore C ABI declarations used by the JNI bridge.
 * Keep signatures synchronized with devfahim00/SparkBoxCore bindings/sparkbox_core.h.
 */
#ifndef SPARKBOX_CORE_H
#define SPARKBOX_CORE_H

#ifdef __cplusplus
extern "C" {
#endif

char *sparkbox_home(void);
void sparkbox_free_string(char *ptr);

#ifdef __cplusplus
}
#endif

#endif
