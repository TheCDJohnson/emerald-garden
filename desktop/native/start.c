// "Emerald Garden.exe": starts the Java machine that lies beside it, in this same process, with desktop.Desktop.
// So the program has its own name and icon in the task bar, and its manifest makes every path UTF-8, also for the cores.
#include <jni.h>
#include <stdio.h>
#include <windows.h>

// Computers with two graphics chips take the fast one.
__declspec(dllexport) DWORD NvOptimusEnablement = 1;
__declspec(dllexport) int AmdPowerXpressRequestHighPerformance = 1;

static char folder[4 * MAX_PATH], jars[32768] = "-Djava.class.path=", options[8][4 * MAX_PATH + 60];

static int no(const char *why) {
    char s[4 * MAX_PATH + 300];
    snprintf(s, sizeof s, "%s\n\nUnpack the whole ZIP into a folder of its own and start it from there.", why);
    wchar_t w[4 * MAX_PATH + 300];
    MultiByteToWideChar(CP_UTF8, 0, s, -1, w, 4 * MAX_PATH + 300);
    MessageBoxW(NULL, w, L"Emerald Garden", MB_ICONERROR);
    return 1;
}

int main(int argc, char **argv) {
    DWORD n = GetModuleFileNameA(NULL, folder, sizeof folder - 1);
    char *end = strrchr(folder, '\\');
    if (!n || !end) return no("Emerald Garden does not know where it is.");
    char exe[4 * MAX_PATH];
    strcpy(exe, folder);
    *end = 0;

    char path[4 * MAX_PATH + 60];
    snprintf(path, sizeof path, "%s\\app\\*.jar", folder);
    WIN32_FIND_DATAA f;
    HANDLE all = FindFirstFileA(path, &f);
    if (all == INVALID_HANDLE_VALUE) return no("Some files of Emerald Garden are missing.");
    size_t at = strlen(jars);
    do at += (size_t)snprintf(jars + at, sizeof jars - at, "%s\\app\\%s;", folder, f.cFileName); while (at < sizeof jars && FindNextFileA(all, &f));
    FindClose(all);

    snprintf(path, sizeof path, "%s\\runtime\\bin", folder);
    SetDllDirectoryA(path);
    snprintf(path, sizeof path, "%s\\runtime\\bin\\server\\jvm.dll", folder);
    HMODULE jvm = LoadLibraryA(path);
    if (!jvm) return no("The runtime folder of Emerald Garden is missing or damaged.");
    SetDllDirectoryA(NULL);

    JavaVMOption o[24];
    int count = 0;
    o[count++].optionString = jars;
    static const char *const PLACES[] = {"eg.data=%s\\data", "eg.libs=%s\\lib", "java.library.path=%s\\lib", "skija.library.path=%s\\lib", "org.lwjgl.librarypath=%s\\lib"};
    for (int i = 0; i < 5; i++) {
        char *to = options[i];
        strcpy(to, "-D");
        snprintf(to + 2, sizeof options[i] - 2, PLACES[i], folder);
        o[count++].optionString = to;
    }
    snprintf(options[5], sizeof options[5], "-Deg.exe=%s", exe);
    o[count++].optionString = options[5];
    // What Java writes when something breaks goes beside the player's files, not wherever we were started from.
    const char *local = getenv("LOCALAPPDATA");
    if (local && snprintf(options[6], sizeof options[6], "-XX:ErrorFile=%s\\Emerald Garden\\crash-%%p.txt", local) < (int)sizeof options[6]) o[count++].optionString = options[6];
    static char *const REST[] = {"-Xms64m", "-Xmx768m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=4", "-Xshare:auto", "-XX:-CreateCoredumpOnCrash", "-Dorg.lwjgl.system.allocator=system"};
    for (size_t i = 0; i < sizeof REST / sizeof *REST; i++) o[count++].optionString = REST[i];
    // -Dname=value goes to Java, for trying things. The rest is for the program.
    int first = 1;
    for (; first < argc && !strncmp(argv[first], "-D", 2) && count < 25; first++) o[count++].optionString = argv[first];

    JavaVMInitArgs a = {.version = JNI_VERSION_10, .nOptions = count, .options = o, .ignoreUnrecognized = JNI_TRUE};
    JavaVM *vm;
    JNIEnv *e;
    jint (JNICALL *create)(JavaVM **, void **, void *) = (void *)GetProcAddress(jvm, "JNI_CreateJavaVM");
    if (!create || create(&vm, (void **)&e, &a) != JNI_OK) return no("The Java runtime of Emerald Garden does not start.");
    jclass c = (*e)->FindClass(e, "desktop/Desktop");
    jmethodID m = c ? (*e)->GetStaticMethodID(e, c, "main", "([Ljava/lang/String;)V") : NULL;
    if (!m) { (*e)->ExceptionDescribe(e); return no("Emerald Garden does not start."); }
    jobjectArray words = (*e)->NewObjectArray(e, argc - first, (*e)->FindClass(e, "java/lang/String"), NULL);
    for (int i = first; i < argc; i++) (*e)->SetObjectArrayElement(e, words, i - first, (*e)->NewStringUTF(e, argv[i]));
    (*e)->CallStaticVoidMethod(e, c, m, words);
    if ((*e)->ExceptionCheck(e)) { (*e)->ExceptionDescribe(e); return no("Emerald Garden ended with an error."); }
    return 0;
}
