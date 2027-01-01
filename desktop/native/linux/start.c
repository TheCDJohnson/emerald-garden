// "emerald-garden": starts the Java machine that lies beside it with desktop.Desktop. Windows has ../start.c for this.
#include <dirent.h>
#include <limits.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>

static char *text(const char *form, const char *a, const char *b) {
    char *s = NULL;
    if (asprintf(&s, form, a, b) < 0) exit(1);
    return s;
}

int main(int argc, char **argv) {
    char exe[PATH_MAX];
    ssize_t n = readlink("/proc/self/exe", exe, sizeof exe - 1);
    if (n <= 0) return 1;
    exe[n] = 0;
    char *folder = strdup(exe);
    *strrchr(folder, '/') = 0;

    char **to = calloc((size_t)argc + 24, sizeof *to);
    int count = 0;
    char *java = text("%s/runtime/bin/%s", folder, "java");
    to[count++] = java;
    static const char *const PLACES[] = {"-Deg.data=%s/data%s", "-Deg.libs=%s/lib%s", "-Djava.library.path=%s/lib%s", "-Dskija.library.path=%s/lib%s", "-Dorg.lwjgl.librarypath=%s/lib%s"};
    for (size_t i = 0; i < sizeof PLACES / sizeof *PLACES; i++) to[count++] = text(PLACES[i], folder, "");
    to[count++] = text("-Deg.exe=%s%s", exe, "");
    // What Java writes when something breaks goes beside the player's files, see Desktop.findHome.
    const char *data = getenv("XDG_DATA_HOME"), *home = getenv("HOME");
    if (data && *data) to[count++] = text("-XX:ErrorFile=%s/emerald-garden/crash-%sp.txt", data, "%");
    else if (home) to[count++] = text("-XX:ErrorFile=%s/.local/share/emerald-garden/crash-%sp.txt", home, "%");
    static char *const REST[] = {"-Xss8m", "-Xms64m", "-Xmx768m", "-XX:+UseSerialGC", "-Xshare:auto", "-XX:-CreateCoredumpOnCrash", "-XX:+IgnoreUnrecognizedVMOptions", "-Dorg.lwjgl.system.allocator=system"};
    for (size_t i = 0; i < sizeof REST / sizeof *REST; i++) to[count++] = REST[i];
    // -Dname=value goes to Java, for trying things. The rest is for the program.
    int first = 1;
    for (; first < argc && !strncmp(argv[first], "-D", 2); first++) to[count++] = argv[first];
    to[count++] = "-cp";
    to[count++] = text("%s/app/%s", folder, "*");
    to[count++] = "desktop.Desktop";
    for (; first < argc; first++) to[count++] = argv[first];
    execv(java, to);
    perror("The runtime folder of Emerald Garden is missing or damaged");
    return 1;
}
