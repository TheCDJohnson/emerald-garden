// "Emerald Garden.exe": starts the Java machine that lies beside it, in this same process, with desktop.Desktop.
// So the program has its own name and icon in the task bar, and its manifest makes every path UTF-8, also for the cores.
#include <jni.h>
#include <stdio.h>
#include <windows.h>
#include <initguid.h>
#include <knownfolders.h>
#include <shlobj.h>
#include <shobjidl.h>
#include <stdbool.h>
#include <stdlib.h>
#include <stdint.h>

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

/** Windows' file dialog, in a process of its own: it brings along whatever other programs have added to it (cloud drives, archivers),
 *  and that must neither meet Java's libraries nor end the app. --pick WINDOW open|many|save|free [NAME]. Writes the paths, one on each line. */
static int pick(int argc, char **argv) {
    if (argc < 4) return 2;
    HWND over = (HWND)(intptr_t)strtoll(argv[2], NULL, 10);
    // After a dialog that broke: it left the window behind it switched off.
    if (!strcmp(argv[3], "free")) { EnableWindow(over, TRUE); SetForegroundWindow(over); return 0; }
    bool save = !strcmp(argv[3], "save"), many = !strcmp(argv[3], "many");
    if (FAILED(CoInitializeEx(NULL, COINIT_APARTMENTTHREADED | COINIT_DISABLE_OLE1DDE))) return 3;
    IFileDialog *d;
    if (FAILED(CoCreateInstance(save ? &CLSID_FileSaveDialog : &CLSID_FileOpenDialog, NULL, CLSCTX_INPROC_SERVER, save ? &IID_IFileSaveDialog : &IID_IFileOpenDialog, (void **)&d))) return 4;
    FILEOPENDIALOGOPTIONS how = 0;
    d->lpVtbl->GetOptions(d, &how);
    d->lpVtbl->SetOptions(d, how | FOS_FORCEFILESYSTEM | FOS_NOCHANGEDIR | (many ? FOS_ALLOWMULTISELECT : 0));
    if (save && argc > 4) {
        WCHAR name[MAX_PATH];
        if (MultiByteToWideChar(CP_UTF8, 0, argv[4], -1, name, MAX_PATH)) { d->lpVtbl->SetFileName(d, name); d->lpVtbl->SetDefaultExtension(d, L"zip"); }
    }
    HRESULT r = d->lpVtbl->Show(d, IsWindow(over) ? over : NULL);
    if (r == HRESULT_FROM_WIN32(ERROR_CANCELLED)) return 0;
    if (FAILED(r)) return 5;
    IShellItemArray *all = NULL;
    DWORD n = 1;
    if (!save && (FAILED(((IFileOpenDialog *)d)->lpVtbl->GetResults((IFileOpenDialog *)d, &all)) || FAILED(all->lpVtbl->GetCount(all, &n)))) return 6;
    for (DWORD i = 0; i < n; i++) {
        IShellItem *item;
        PWSTR wide;
        if (FAILED(save ? d->lpVtbl->GetResult(d, &item) : all->lpVtbl->GetItemAt(all, i, &item)) || FAILED(item->lpVtbl->GetDisplayName(item, SIGDN_FILESYSPATH, &wide))) continue;
        static char text[32768 * 3];
        int length = WideCharToMultiByte(CP_UTF8, 0, wide, -1, text, sizeof text - 1, NULL, NULL);
        if (length > 0) { DWORD done; text[length - 1] = '\n'; WriteFile(GetStdHandle(STD_OUTPUT_HANDLE), text, (DWORD)length, &done, NULL); }
    }
    // Not through the add-ons' own endings. All that matters is written.
    TerminateProcess(GetCurrentProcess(), 0);
    return 0;
}

int main(int argc, char **argv) {
    DWORD n = GetModuleFileNameA(NULL, folder, sizeof folder - 1);
    char *end = strrchr(folder, '\\');
    if (!n || !end) return no("Emerald Garden does not know where it is.");
    char exe[4 * MAX_PATH];
    strcpy(exe, folder);
    *end = 0;

    if (argc > 1 && !strcmp(argv[1], "--pick")) return pick(argc, argv);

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

    JavaVMOption o[40];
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
    // Where the player keeps things. These can be anywhere, so Windows says it.
    static char known[3][4 * MAX_PATH + 40];
    static const KNOWNFOLDERID *const FOLDERS[] = {&FOLDERID_Downloads, &FOLDERID_Documents, &FOLDERID_Desktop};
    static const char *const NAMES[] = {"downloads", "documents", "desktop"};
    for (int i = 0; i < 3; i++) {
        PWSTR wide = NULL;
        if (SUCCEEDED(SHGetKnownFolderPath(FOLDERS[i], KF_FLAG_DONT_VERIFY, NULL, &wide))) {
            int from = snprintf(known[i], sizeof known[i], "-Deg.%s=", NAMES[i]);
            if (WideCharToMultiByte(CP_UTF8, 0, wide, -1, known[i] + from, (int)sizeof known[i] - from, NULL, NULL) > 0) o[count++].optionString = known[i];
        }
        CoTaskMemFree(wide);
    }
    static char *const REST[] = {"-Xms64m", "-Xmx768m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=4", "-Xshare:auto", "-XX:-CreateCoredumpOnCrash", "-Dorg.lwjgl.system.allocator=system"};
    for (size_t i = 0; i < sizeof REST / sizeof *REST; i++) o[count++].optionString = REST[i];
    // -Dname=value goes to Java, for trying things. The rest is for the program.
    int first = 1;
    for (; first < argc && !strncmp(argv[first], "-D", 2) && count < 40; first++) o[count++].optionString = argv[first];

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
