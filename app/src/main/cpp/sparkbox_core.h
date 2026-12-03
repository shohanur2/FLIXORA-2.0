#ifndef SPARKBOX_CORE_H
#define SPARKBOX_CORE_H

#ifdef __cplusplus
extern "C" {
#endif

char *sparkbox_core_version(void);
char *sparkbox_set_block_adult(int blocked);
char *sparkbox_home(void);
char *sparkbox_suggest(const char *query);
char *sparkbox_search(const char *query, int page, int per_page);
char *sparkbox_detail_rich(const char *item_json);
char *sparkbox_play_detail(const char *item_json);
char *sparkbox_seasons(const char *subject_id);
char *sparkbox_streams(const char *detail_json, int se, int ep, int is_series);
char *sparkbox_streams_fast(const char *detail_json, int se, int ep, int is_series);
char *sparkbox_type_label(int subject_type);
char *sparkbox_stream_kinds(void);
void sparkbox_free_string(char *ptr);

#ifdef __cplusplus
}
#endif

#endif
