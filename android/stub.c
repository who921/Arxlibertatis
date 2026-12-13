#include <fcntl.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
extern int main(int, char **);
__attribute__((visibility("default"))) int SDL_main(int argc, char **argv) {
    for (int i = 0; i < argc; i++) {
        if (strncmp(argv[i], "--user-dir=", 11) == 0) {
            char p[1024];
            snprintf(p, sizeof p, "%s/arx_stdout.log", argv[i] + 11);
            int fd = open(p, O_WRONLY | O_CREAT | O_TRUNC, 0644);
            if (fd >= 0) { dup2(fd, 1); dup2(fd, 2); close(fd); }
        }
    }
    setvbuf(stdout, NULL, _IOLBF, 0);
    return main(argc, argv);
}
