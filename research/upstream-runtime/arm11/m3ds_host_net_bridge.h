#pragma once

#include <stdint.h>

int32_t m3ds_host_net_open(int32_t port, int32_t peers, uint32_t id_seed);
int32_t m3ds_host_net_multicast(const char *group, int32_t port);
void m3ds_host_net_close(void);
int32_t m3ds_host_net_begin_transition(const void *snapshot, int32_t size);
void m3ds_host_net_end_transition(void);
/* details contains peer slot, IPv4 address in network byte order and payload bytes. */
int32_t m3ds_host_net_poll(void *payload, int32_t capacity, uint32_t *details);
int32_t m3ds_host_net_send(int32_t peer, const void *payload, int32_t size, int32_t reliable);
void m3ds_host_net_disconnect(int32_t peer);
int32_t m3ds_host_net_advertise(const void *payload, int32_t size);
