#include "m3ds_host_net_bridge.h"
#include "net/mindustry_host_socket.h"
#include "net_3ds.h"
#include <3ds.h>
#include <string.h>

static M3dsNet3dsContext context;
static M3dsNetHostSocket *host;
static LightLock host_lock;
static Thread transition_worker;
static Handle transition_done;
static uint8_t transition_snapshot[64];
static size_t transition_size;

static void keep_host_peers_connected(void *arg) {
    M3dsNetHostSocket *socket = arg;
    while (true) {
        Result waited = svcWaitSynchronization(transition_done, INT64_C(3000000000));
        if (R_DESCRIPTION(waited) != RD_TIMEOUT) break;
        LightLock_Lock(&host_lock);
        m3ds_net_host_socket_transition_keepalive(socket, transition_snapshot, transition_size);
        LightLock_Unlock(&host_lock);
    }
}

int32_t m3ds_host_net_begin_transition(const void *snapshot, int32_t size) {
    if (!host || transition_worker || !snapshot || size <= 0 || (size_t)size > sizeof(transition_snapshot)) return 0;
    int32_t priority;
    if (R_FAILED(svcGetThreadPriority(&priority, CUR_THREAD_HANDLE))) return 0;
    if (priority > 0x18) priority--;
    if (R_FAILED(svcCreateEvent(&transition_done, RESET_STICKY))) return 0;
    memcpy(transition_snapshot, snapshot, (size_t)size);
    transition_size = (size_t)size;
    transition_worker = threadCreate(keep_host_peers_connected, host, 8 * 1024, priority, -2, false);
    if (!transition_worker) svcCloseHandle(transition_done);
    return transition_worker != NULL;
}

void m3ds_host_net_end_transition(void) {
    if (!transition_worker) return;
    svcSignalEvent(transition_done);
    threadJoin(transition_worker, UINT64_MAX);
    threadFree(transition_worker);
    svcCloseHandle(transition_done);
    transition_worker = NULL;
}

int32_t m3ds_host_net_open(int32_t port, int32_t peers, uint32_t id_seed) {
    if (host || port <= 0 || port > UINT16_MAX || peers <= 0) return 0;
    M3dsNetTransport client_callbacks;
    if (!m3ds_net_3ds_init(&client_callbacks, &context)) return 0;
    host = m3ds_net_host_socket_open((uint16_t)port, (unsigned)peers, id_seed);
    if (host) LightLock_Init(&host_lock);
    else m3ds_net_3ds_exit(&context);
    return host != NULL;
}

int32_t m3ds_host_net_multicast(const char *group, int32_t port) {
    return port > 0 && port <= UINT16_MAX &&
        m3ds_net_host_socket_listen_multicast(host, group, (uint16_t)port);
}

void m3ds_host_net_close(void) {
    if (!host) return;
    m3ds_host_net_end_transition();
    m3ds_net_host_socket_close(host);
    host = NULL;
    m3ds_net_3ds_exit(&context);
}

int32_t m3ds_host_net_poll(void *payload, int32_t capacity, uint32_t *details) {
    if (!host || !details || capacity < 0) return M3DS_HOST_EVENT_NONE;
    LightLock_Lock(&host_lock);
    M3dsNetHostEvent event = m3ds_net_host_socket_poll(host, payload, (size_t)capacity);
    LightLock_Unlock(&host_lock);
    details[0] = event.peer;
    details[1] = event.ipv4;
    details[2] = (uint32_t)event.size;
    return event.kind;
}

int32_t m3ds_host_net_send(int32_t peer, const void *payload, int32_t size, int32_t reliable) {
    if (!host || peer < 0 || size <= 0) return 0;
    LightLock_Lock(&host_lock);
    bool sent = m3ds_net_host_socket_send(host, (unsigned)peer, payload, (size_t)size, reliable != 0);
    LightLock_Unlock(&host_lock);
    return sent;
}

void m3ds_host_net_disconnect(int32_t peer) {
    if (!host || peer < 0) return;
    LightLock_Lock(&host_lock);
    m3ds_net_host_socket_disconnect(host, (unsigned)peer);
    LightLock_Unlock(&host_lock);
}

int32_t m3ds_host_net_advertise(const void *payload, int32_t size) {
    return size > 0 && m3ds_net_host_socket_advertise(host, payload, (size_t)size);
}
