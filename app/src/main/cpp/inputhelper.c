#define _GNU_SOURCE
/*
 * Root input helper for Thor RustDesk Input.
 *
 * Started as root through AYN's pservice. Connects back to the app over an abstract Unix socket
 * (both peers verify the other's UID) and creates a uinput relative mouse. No keyboard device: a
 * physical keyboard would make Android hide the on-screen keyboard. The app sends one command per line:
 *
 *   M <dx> <dy>      relative mouse move
 *   B <btn> <0|1>    mouse button (0 left, 1 right, 2 middle)
 *   W <v> <h>        wheel notches (vertical, horizontal)
 *   K <code> <0|1>   key (Linux input event code, 1..255)
 *   Q                quit
 *
 * When the socket closes, both devices are destroyed and the helper exits.
 */
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <signal.h>
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <unistd.h>

static int mouse_fd = -1;
static int kbd_fd = -1;

static void emit(int fd, int type, int code, int value) {
    struct input_event ev;
    memset(&ev, 0, sizeof(ev));
    ev.type = type;
    ev.code = code;
    ev.value = value;
    if (write(fd, &ev, sizeof(ev)) < 0) { /* device gone; nothing sensible to do */ }
}

static int create_device(const char *name, int product, int mouse) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) return -1;
    ioctl(fd, UI_SET_EVBIT, EV_SYN);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    if (mouse) {
        ioctl(fd, UI_SET_EVBIT, EV_REL);
        ioctl(fd, UI_SET_RELBIT, REL_X);
        ioctl(fd, UI_SET_RELBIT, REL_Y);
        ioctl(fd, UI_SET_RELBIT, REL_WHEEL);
        ioctl(fd, UI_SET_RELBIT, REL_HWHEEL);
        ioctl(fd, UI_SET_KEYBIT, BTN_LEFT);
        ioctl(fd, UI_SET_KEYBIT, BTN_RIGHT);
        ioctl(fd, UI_SET_KEYBIT, BTN_MIDDLE);
    } else {
        for (int k = 1; k < 256; k++) ioctl(fd, UI_SET_KEYBIT, k);
    }
    struct uinput_setup us;
    memset(&us, 0, sizeof(us));
    us.id.bustype = BUS_USB;
    us.id.vendor = 0x1209;
    us.id.product = product;
    us.id.version = 1;
    snprintf(us.name, sizeof(us.name), "%s", name);
    if (ioctl(fd, UI_DEV_SETUP, &us) < 0 || ioctl(fd, UI_DEV_CREATE) < 0) {
        close(fd);
        return -1;
    }
    return fd;
}

static void destroy_all(void) {
    if (mouse_fd >= 0) { ioctl(mouse_fd, UI_DEV_DESTROY); close(mouse_fd); mouse_fd = -1; }
    if (kbd_fd >= 0) { ioctl(kbd_fd, UI_DEV_DESTROY); close(kbd_fd); kbd_fd = -1; }
}

static void on_signal(int sig) {
    (void)sig;
    destroy_all();
    _exit(0);
}

static int connect_app(const char *name, uid_t expected_uid) {
    struct sockaddr_un addr;
    size_t len = strlen(name);
    if (len + 1 >= sizeof(addr.sun_path)) return -1;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    memcpy(addr.sun_path + 1, name, len); /* abstract namespace: leading NUL */
    socklen_t alen = (socklen_t)(offsetof(struct sockaddr_un, sun_path) + 1 + len);
    for (int attempt = 0; attempt < 50; attempt++) {
        int s = socket(AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC, 0);
        if (s < 0) return -1;
        if (connect(s, (struct sockaddr *)&addr, alen) == 0) {
            struct ucred peer;
            socklen_t peer_size = sizeof(peer);
            if (getsockopt(s, SOL_SOCKET, SO_PEERCRED, &peer, &peer_size) == 0 && peer.uid == expected_uid) {
                return s;
            }
            close(s);
            return -1;
        }
        close(s);
        usleep(100 * 1000);
    }
    return -1;
}

static void handle(char *line) {
    int a = 0, b = 0;
    switch (line[0]) {
    case 'M':
        if (sscanf(line + 1, "%d %d", &a, &b) == 2 && mouse_fd >= 0) {
            if (a) emit(mouse_fd, EV_REL, REL_X, a);
            if (b) emit(mouse_fd, EV_REL, REL_Y, b);
            emit(mouse_fd, EV_SYN, SYN_REPORT, 0);
        }
        break;
    case 'B':
        if (sscanf(line + 1, "%d %d", &a, &b) == 2 && mouse_fd >= 0 && a >= 0 && a <= 2) {
            static const int btn[] = { BTN_LEFT, BTN_RIGHT, BTN_MIDDLE };
            emit(mouse_fd, EV_KEY, btn[a], b ? 1 : 0);
            emit(mouse_fd, EV_SYN, SYN_REPORT, 0);
        }
        break;
    case 'W':
        if (sscanf(line + 1, "%d %d", &a, &b) == 2 && mouse_fd >= 0) {
            if (a) emit(mouse_fd, EV_REL, REL_WHEEL, a);
            if (b) emit(mouse_fd, EV_REL, REL_HWHEEL, b);
            emit(mouse_fd, EV_SYN, SYN_REPORT, 0);
        }
        break;
    case 'K':
        if (sscanf(line + 1, "%d %d", &a, &b) == 2 && kbd_fd >= 0 && a > 0 && a < 256) {
            emit(kbd_fd, EV_KEY, a, b ? 1 : 0);
            emit(kbd_fd, EV_SYN, SYN_REPORT, 0);
        }
        break;
    case 'Q':
        destroy_all();
        _exit(0);
    default:
        break;
    }
}

int main(int argc, char **argv) {
    if (argc != 3) return 2;
    char *end;
    unsigned long uid = strtoul(argv[2], &end, 10);
    if (*end || uid == 0 || uid >= (uid_t)-1) return 2;
    signal(SIGPIPE, SIG_IGN);
    signal(SIGTERM, on_signal);
    signal(SIGINT, on_signal);
    signal(SIGHUP, SIG_IGN);

    int s = connect_app(argv[1], (uid_t)uid);
    if (s < 0) return 1;

    mouse_fd = create_device("Thor RustDesk Touchpad", 0x7401, 1);
    char status[64];
    int n = snprintf(status, sizeof(status), "READY %d %d\n", mouse_fd >= 0, kbd_fd >= 0);
    if (write(s, status, (size_t)n) < 0) { destroy_all(); return 1; }

    char buf[4096];
    size_t used = 0;
    for (;;) {
        ssize_t r = read(s, buf + used, sizeof(buf) - 1 - used);
        if (r < 0 && errno == EINTR) continue;
        if (r <= 0) break;
        used += (size_t)r;
        size_t start = 0;
        for (size_t i = 0; i < used; i++) {
            if (buf[i] == '\n') {
                buf[i] = 0;
                handle(buf + start);
                start = i + 1;
            }
        }
        if (start > 0) {
            memmove(buf, buf + start, used - start);
            used -= start;
        } else if (used >= sizeof(buf) - 1) {
            used = 0; /* overlong garbage line */
        }
    }
    destroy_all();
    return 0;
}
