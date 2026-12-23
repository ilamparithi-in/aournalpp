#define _GNU_SOURCE
#include <dlfcn.h>
#include <stddef.h>
#include <unistd.h>
#include <string.h>
#include <stdlib.h>
#include <stdio.h>
#include <stdint.h>
#include <fcntl.h>
#include <errno.h>
#include <math.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <pthread.h>

/* ========================================================================= */
/* 1. /proc/self/exe Shim for Android                                        */
/* ========================================================================= */

typedef ssize_t (*real_readlink_t)(const char *, char *, size_t);
typedef ssize_t (*real_readlinkat_t)(int, const char *, char *, size_t);

static real_readlink_t sys_readlink = NULL;
static real_readlinkat_t sys_readlinkat = NULL;

static int is_proc_self_exe(const char *path) {
    if (!path) return 0;
    return (strcmp(path, "/proc/self/exe") == 0 ||
            strcmp(path, "/proc/thread-self/exe") == 0);
}

static ssize_t get_fake_exe(char *buf, size_t bufsiz) {
    const char *fake_exe = getenv("XOPP_FAKE_EXE");
    if (fake_exe && *fake_exe) {
        size_t len = strlen(fake_exe);
        if (len > bufsiz) len = bufsiz;
        memcpy(buf, fake_exe, len);
        return (ssize_t)len;
    }
    const char *prefix = getenv("PREFIX");
    if (prefix && *prefix) {
        char fake_path[1024];
        snprintf(fake_path, sizeof(fake_path), "%s/bin/xournalpp", prefix);
        size_t len = strlen(fake_path);
        if (len > bufsiz) len = bufsiz;
        memcpy(buf, fake_path, len);
        return (ssize_t)len;
    }
    return -1;
}

__attribute__((visibility("default")))
ssize_t readlink(const char *pathname, char *buf, size_t bufsiz) {
    if (is_proc_self_exe(pathname)) {
        ssize_t res = get_fake_exe(buf, bufsiz);
        if (res > 0) return res;
    }
    if (!sys_readlink) {
        sys_readlink = (real_readlink_t)dlsym(RTLD_NEXT, "readlink");
    }
    if (sys_readlink) {
        return sys_readlink(pathname, buf, bufsiz);
    }
    return -1;
}

__attribute__((visibility("default")))
ssize_t readlinkat(int dirfd, const char *pathname, char *buf, size_t bufsiz) {
    if (is_proc_self_exe(pathname)) {
        ssize_t res = get_fake_exe(buf, bufsiz);
        if (res > 0) return res;
    }
    if (!sys_readlinkat) {
        sys_readlinkat = (real_readlinkat_t)dlsym(RTLD_NEXT, "readlinkat");
    }
    if (sys_readlinkat) {
        return sys_readlinkat(dirfd, pathname, buf, bufsiz);
    }
    return -1;
}

/* ========================================================================= */
/* 2. GTK Android IME Bridge Support                                        */
/* ========================================================================= */

static int ime_sock_fd = -1;

static void ensure_ime_socket(void) {
    if (ime_sock_fd >= 0) return;

    ime_sock_fd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (ime_sock_fd < 0) return;

    struct sockaddr_un addr;
    memset(&addr, 0, sizeof(addr));
    addr.sun_family = AF_UNIX;
    addr.sun_path[0] = '\0';
    const char *abstract_name = "aournal_ime_bridge";
    strncpy(&addr.sun_path[1], abstract_name, sizeof(addr.sun_path) - 2);

    socklen_t len = sizeof(sa_family_t) + 1 + strlen(abstract_name);

    if (connect(ime_sock_fd, (struct sockaddr *)&addr, len) < 0) {
        close(ime_sock_fd);
        ime_sock_fd = -1;
        return;
    }

    int flags = fcntl(ime_sock_fd, F_GETFL, 0);
    if (flags >= 0) {
        fcntl(ime_sock_fd, F_SETFL, flags | O_NONBLOCK);
    }
}

static pthread_mutex_t g_ime_sock_mutex = PTHREAD_MUTEX_INITIALIZER;

static void send_ime_event(const char *event) {
    pthread_mutex_lock(&g_ime_sock_mutex);
    ensure_ime_socket();
    if (ime_sock_fd >= 0) {
        size_t len = strlen(event);
        ssize_t written = send(ime_sock_fd, event, len, MSG_NOSIGNAL | MSG_DONTWAIT);
        if (written < 0 && errno != EAGAIN && errno != EWOULDBLOCK) {
            close(ime_sock_fd);
            ime_sock_fd = -1;
        }
    }
    pthread_mutex_unlock(&g_ime_sock_mutex);
}

typedef void (*real_gtk_im_context_focus_in_t)(void *);
typedef void (*real_gtk_im_context_focus_out_t)(void *);

static real_gtk_im_context_focus_in_t real_gtk_im_context_focus_in = NULL;
static real_gtk_im_context_focus_out_t real_gtk_im_context_focus_out = NULL;

__attribute__((visibility("default")))
void gtk_im_context_focus_in(void *context) {
    send_ime_event("FOCUS_IN\n");
    if (!real_gtk_im_context_focus_in) {
        real_gtk_im_context_focus_in = (real_gtk_im_context_focus_in_t)dlsym(RTLD_NEXT, "gtk_im_context_focus_in");
    }
    if (real_gtk_im_context_focus_in) {
        real_gtk_im_context_focus_in(context);
    }
}

__attribute__((visibility("default")))
void gtk_im_context_focus_out(void *context) {
    send_ime_event("FOCUS_OUT\n");
    if (!real_gtk_im_context_focus_out) {
        real_gtk_im_context_focus_out = (real_gtk_im_context_focus_out_t)dlsym(RTLD_NEXT, "gtk_im_context_focus_out");
    }
    if (real_gtk_im_context_focus_out) {
        real_gtk_im_context_focus_out(context);
    }
}

/* ========================================================================= */
/* 3. GNU gettext & GLib i18n Translation Engine                             */
/* ========================================================================= */

#define MAX_MO_CATALOGS 32

typedef struct {
    char domain[64];
    char lang[64];
    const uint8_t *data;
    size_t size;
    uint32_t count;
    uint32_t orig_tab;
    uint32_t trans_tab;
} mo_catalog_t;

static mo_catalog_t g_catalogs[MAX_MO_CATALOGS];
static int g_num_catalogs = 0;
static pthread_mutex_t g_mo_mutex = PTHREAD_MUTEX_INITIALIZER;

typedef struct {
    char domain[64];
    char dir[1024];
} textdomain_dir_t;

static textdomain_dir_t g_domain_dirs[16];
static int g_num_domain_dirs = 0;
static char g_current_domain[64] = "xournalpp";
static char g_current_locale[64] = "";

static const char *get_domain_dir(const char *domain, char *def_buf, size_t def_buf_len) {
    if (!domain || !*domain) domain = g_current_domain;
    for (int i = 0; i < g_num_domain_dirs; i++) {
        if (strcmp(g_domain_dirs[i].domain, domain) == 0) {
            return g_domain_dirs[i].dir;
        }
    }
    const char *textdomaindir = getenv("TEXTDOMAINDIR");
    if (textdomaindir && *textdomaindir) return textdomaindir;

    const char *prefix = getenv("PREFIX");
    if (prefix && *prefix && def_buf && def_buf_len > 0) {
        snprintf(def_buf, def_buf_len, "%s/share/locale", prefix);
        return def_buf;
    }
    return "/data/data/dev.ilamparithi.aournalpp/files/usr/share/locale";
}

static void normalize_lang(const char *raw, char *out, size_t out_len) {
    if (!raw || !*raw) {
        out[0] = '\0';
        return;
    }
    size_t i = 0;
    while (raw[i] && raw[i] != '.' && raw[i] != '@' && i < out_len - 1) {
        out[i] = raw[i];
        i++;
    }
    out[i] = '\0';
}

static int try_mmap_mo(const char *filepath, mo_catalog_t *cat) {
    int fd = open(filepath, O_RDONLY);
    if (fd < 0) return 0;
    struct stat st;
    if (fstat(fd, &st) < 0 || st.st_size < 28 || (uint64_t)st.st_size > (uint64_t)SIZE_MAX) {
        close(fd);
        return 0;
    }
    size_t file_size = (size_t)st.st_size;
    void *map = mmap(NULL, file_size, PROT_READ, MAP_SHARED, fd, 0);
    close(fd);
    if (map == MAP_FAILED) return 0;

    const uint32_t *hdr = (const uint32_t *)map;
    // GNU MO magic number: 0x950412de
    if (hdr[0] != 0x950412de) {
        munmap(map, file_size);
        return 0;
    }

    uint32_t count = hdr[2];
    uint32_t orig_tab = hdr[3];
    uint32_t trans_tab = hdr[4];

    // Validate header counts and table offsets against mapped file bounds to prevent OOB reads.
    if (count > (uint32_t)(INT32_MAX / 2) ||
        orig_tab < 28 || trans_tab < 28 ||
        (orig_tab & 3u) != 0 || (trans_tab & 3u) != 0 ||
        (uint64_t)orig_tab + (uint64_t)count * 8u > (uint64_t)file_size ||
        (uint64_t)trans_tab + (uint64_t)count * 8u > (uint64_t)file_size) {
        munmap(map, file_size);
        return 0;
    }

    cat->data = (const uint8_t *)map;
    cat->size = file_size;
    cat->count = count;
    cat->orig_tab = orig_tab;
    cat->trans_tab = trans_tab;
    return 1;
}

static mo_catalog_t *get_or_load_catalog(const char *domain, const char *lang) {
    if (!domain || !*domain) domain = g_current_domain;
    if (!lang || !*lang) return NULL;

    for (int i = 0; i < g_num_catalogs; i++) {
        if (strcmp(g_catalogs[i].domain, domain) == 0 &&
            strcmp(g_catalogs[i].lang, lang) == 0) {
            return &g_catalogs[i];
        }
    }

    if (g_num_catalogs >= MAX_MO_CATALOGS) return NULL;

    char def_dir_buf[1024];
    const char *base_dir = get_domain_dir(domain, def_dir_buf, sizeof(def_dir_buf));
    char mo_path[1024];

    // Try lang directly: share/locale/<lang>/LC_MESSAGES/<domain>.mo
    snprintf(mo_path, sizeof(mo_path), "%s/%s/LC_MESSAGES/%s.mo", base_dir, lang, domain);

    mo_catalog_t new_cat;
    memset(&new_cat, 0, sizeof(new_cat));
    strncpy(new_cat.domain, domain, sizeof(new_cat.domain) - 1);
    strncpy(new_cat.lang, lang, sizeof(new_cat.lang) - 1);

    if (try_mmap_mo(mo_path, &new_cat)) {
        g_catalogs[g_num_catalogs] = new_cat;
        return &g_catalogs[g_num_catalogs++];
    }

    // Try short lang (e.g. "de_DE" -> "de")
    char short_lang[64];
    normalize_lang(lang, short_lang, sizeof(short_lang));
    char *underscore = strchr(short_lang, '_');
    if (underscore) {
        *underscore = '\0';
        snprintf(mo_path, sizeof(mo_path), "%s/%s/LC_MESSAGES/%s.mo", base_dir, short_lang, domain);
        if (try_mmap_mo(mo_path, &new_cat)) {
            g_catalogs[g_num_catalogs] = new_cat;
            return &g_catalogs[g_num_catalogs++];
        }
    }

    return NULL;
}

static const char *mo_entry_cstr(const mo_catalog_t *cat, uint32_t tab_offset, int index) {
    if (!cat || !cat->data || index < 0 || (uint32_t)index >= cat->count) return NULL;
    uint64_t ent_offset = (uint64_t)tab_offset + (uint64_t)(uint32_t)index * 8u;
    if (ent_offset + 8u > (uint64_t)cat->size) return NULL;
    const uint32_t *ent = (const uint32_t *)(cat->data + ent_offset);
    uint32_t len = ent[0];
    uint32_t off = ent[1];
    if ((uint64_t)off >= (uint64_t)cat->size || (uint64_t)len >= (uint64_t)cat->size - (uint64_t)off) {
        return NULL;
    }
    if (cat->data[(size_t)off + (size_t)len] != '\0') {
        return NULL;
    }
    return (const char *)(cat->data + off);
}

static const char *mo_lookup(mo_catalog_t *cat, const char *key) {
    if (!cat || !cat->data || !key) return NULL;
    int l = 0, r = (int)cat->count - 1;
    while (l <= r) {
        int m = l + (r - l) / 2;
        const char *orig_str = mo_entry_cstr(cat, cat->orig_tab, m);
        if (!orig_str) return NULL;
        int cmp = strcmp(key, orig_str);
        if (cmp == 0) {
            return mo_entry_cstr(cat, cat->trans_tab, m);
        }
        if (cmp < 0) r = m - 1;
        else l = m + 1;
    }
    return NULL;
}

static const char *do_translate(const char *domain, const char *context, const char *msgid) {
    if (!msgid || !*msgid) return msgid;
    if (!domain || !*domain) domain = g_current_domain;

    pthread_mutex_lock(&g_mo_mutex);

    // Determine target languages to try from env or settings
    const char *langs[6] = {NULL};
    int n_langs = 0;
    char lang_buf[256];
    char s_prim[64];
    char s_pref[64];

    const char *env_language = getenv("LANGUAGE");
    if (env_language && *env_language) {
        strncpy(lang_buf, env_language, sizeof(lang_buf) - 1);
        lang_buf[sizeof(lang_buf) - 1] = '\0';
        char *tok = strtok(lang_buf, ":");
        while (tok && n_langs < 4) {
            if (strcmp(tok, "C") != 0 && strcmp(tok, "POSIX") != 0) {
                langs[n_langs++] = tok;
            }
            tok = strtok(NULL, ":");
        }
    }

    if (n_langs == 0 || (n_langs == 1 && strcmp(langs[0], "default") == 0)) {
        const char *env_lc_all = getenv("LC_ALL");
        const char *env_lc_msgs = getenv("LC_MESSAGES");
        const char *env_lang = getenv("LANG");
        const char *primary = env_lc_all ? env_lc_all : (env_lc_msgs ? env_lc_msgs : (env_lang ? env_lang : g_current_locale));
        if (primary && *primary && strcmp(primary, "C") != 0 && strcmp(primary, "POSIX") != 0 && strcmp(primary, "default") != 0) {
            normalize_lang(primary, s_prim, sizeof(s_prim));
            langs[0] = s_prim;
            n_langs = 1;
        } else {
            // Fallback: Read preferredLocale from settings.xml
            const char *home = getenv("HOME");
            const char *config_home = getenv("XDG_CONFIG_HOME");
            char cfg_path[1024];
            if (config_home && *config_home) {
                snprintf(cfg_path, sizeof(cfg_path), "%s/xournalpp/settings.xml", config_home);
            } else if (home && *home) {
                snprintf(cfg_path, sizeof(cfg_path), "%s/.config/xournalpp/settings.xml", home);
            } else {
                cfg_path[0] = '\0';
            }
            if (cfg_path[0]) {
                FILE *fp = fopen(cfg_path, "r");
                if (fp) {
                    char line[512];
                    while (fgets(line, sizeof(line), fp)) {
                        char *p = strstr(line, "name=\"preferredLocale\"");
                        if (p) {
                            char *v = strstr(p, "value=\"");
                            if (v) {
                                v += 7;
                                char *endq = strchr(v, '"');
                                if (endq && endq > v) {
                                    size_t len = (size_t)(endq - v);
                                    if (len < sizeof(s_pref)) {
                                        memcpy(s_pref, v, len);
                                        s_pref[len] = '\0';
                                        if (strcmp(s_pref, "default") != 0 && strcmp(s_pref, "system") != 0) {
                                            langs[0] = s_pref;
                                            n_langs = 1;
                                        }
                                    }
                                }
                            }
                            break;
                        }
                    }
                    fclose(fp);
                }
            }
        }
    }

    for (int i = 0; i < n_langs; i++) {
        mo_catalog_t *cat = get_or_load_catalog(domain, langs[i]);
        if (!cat && domain && strcmp(domain, "xournalpp") != 0) {
            cat = get_or_load_catalog("xournalpp", langs[i]);
        }
        if (!cat) continue;

        // 1. Try with context: "context\x04msgid"
        if (context && *context) {
            char ctx_buf[2048];
            size_t c_len = strlen(context);
            size_t m_len = strlen(msgid);
            if (c_len + 1 + m_len < sizeof(ctx_buf)) {
                memcpy(ctx_buf, context, c_len);
                ctx_buf[c_len] = '\x04';
                memcpy(ctx_buf + c_len + 1, msgid, m_len + 1);
                const char *res = mo_lookup(cat, ctx_buf);
                if (res) {
                    pthread_mutex_unlock(&g_mo_mutex);
                    return res;
                }
            }
        }

        // 2. Try plain msgid
        const char *res = mo_lookup(cat, msgid);
        if (res) {
            pthread_mutex_unlock(&g_mo_mutex);
            return res;
        }

        // 3. Fallback: Mnemonic underscore mismatch (e.g. "_Preferences" vs "Preferences")
        if (msgid[0] == '_' && msgid[1] != '\0') {
            res = mo_lookup(cat, msgid + 1);
            if (res) {
                pthread_mutex_unlock(&g_mo_mutex);
                return res;
            }
        } else {
            char mnem_buf[2048];
            mnem_buf[0] = '_';
            size_t m_len = strlen(msgid);
            if (m_len + 2 < sizeof(mnem_buf)) {
                memcpy(mnem_buf + 1, msgid, m_len + 1);
                res = mo_lookup(cat, mnem_buf);
                if (res) {
                    pthread_mutex_unlock(&g_mo_mutex);
                    return res;
                }
            }
        }
    }

    pthread_mutex_unlock(&g_mo_mutex);
    return msgid;
}

__attribute__((visibility("default")))
const char *g_dpgettext2(const char *domain, const char *context, const char *msgid) {
    return do_translate(domain, context, msgid);
}

__attribute__((visibility("default")))
const char *g_dgettext(const char *domain, const char *msgid) {
    return do_translate(domain, NULL, msgid);
}

__attribute__((visibility("default")))
const char *g_dpgettext(const char *domain, const char *msgctxtid, size_t msgidoffset) {
    if (!msgctxtid) return NULL;
    if (msgidoffset > 0) {
        const char *trans = do_translate(domain, NULL, msgctxtid);
        if (trans != msgctxtid) return trans;
        return msgctxtid + msgidoffset;
    }
    return do_translate(domain, NULL, msgctxtid);
}

__attribute__((visibility("default")))
const char *g_dcgettext(const char *domain, const char *msgid, int category) {
    (void)category;
    return do_translate(domain, NULL, msgid);
}

__attribute__((visibility("default")))
const char *dgettext(const char *domain, const char *msgid) {
    return do_translate(domain, NULL, msgid);
}

__attribute__((visibility("default")))
const char *gettext(const char *msgid) {
    return do_translate(NULL, NULL, msgid);
}

__attribute__((visibility("default")))
const char *dcgettext(const char *domain, const char *msgid, int category) {
    (void)category;
    return do_translate(domain, NULL, msgid);
}

__attribute__((visibility("default")))
char *bindtextdomain(const char *domainname, const char *dirname) {
    if (!domainname || !*domainname) return NULL;
    pthread_mutex_lock(&g_mo_mutex);
    for (int i = 0; i < g_num_domain_dirs; i++) {
        if (strcmp(g_domain_dirs[i].domain, domainname) == 0) {
            if (dirname) {
                strncpy(g_domain_dirs[i].dir, dirname, sizeof(g_domain_dirs[i].dir) - 1);
                g_domain_dirs[i].dir[sizeof(g_domain_dirs[i].dir) - 1] = '\0';
            }
            char *ret = g_domain_dirs[i].dir;
            pthread_mutex_unlock(&g_mo_mutex);
            return ret;
        }
    }
    if (dirname && g_num_domain_dirs < 16) {
        strncpy(g_domain_dirs[g_num_domain_dirs].domain, domainname, sizeof(g_domain_dirs[g_num_domain_dirs].domain) - 1);
        g_domain_dirs[g_num_domain_dirs].domain[sizeof(g_domain_dirs[g_num_domain_dirs].domain) - 1] = '\0';
        strncpy(g_domain_dirs[g_num_domain_dirs].dir, dirname, sizeof(g_domain_dirs[g_num_domain_dirs].dir) - 1);
        g_domain_dirs[g_num_domain_dirs].dir[sizeof(g_domain_dirs[g_num_domain_dirs].dir) - 1] = '\0';
        char *ret = g_domain_dirs[g_num_domain_dirs].dir;
        g_num_domain_dirs++;
        pthread_mutex_unlock(&g_mo_mutex);
        return ret;
    }
    pthread_mutex_unlock(&g_mo_mutex);
    return (char *)dirname;
}

__attribute__((visibility("default")))
char *textdomain(const char *domainname) {
    if (domainname && *domainname) {
        pthread_mutex_lock(&g_mo_mutex);
        strncpy(g_current_domain, domainname, sizeof(g_current_domain) - 1);
        g_current_domain[sizeof(g_current_domain) - 1] = '\0';
        pthread_mutex_unlock(&g_mo_mutex);
    }
    return g_current_domain;
}

typedef char *(*real_setlocale_t)(int, const char *);
static real_setlocale_t sys_setlocale = NULL;

__attribute__((visibility("default")))
char *setlocale(int category, const char *locale) {
    if (!sys_setlocale) {
        sys_setlocale = (real_setlocale_t)dlsym(RTLD_NEXT, "setlocale");
    }
    char *res = sys_setlocale ? sys_setlocale(category, locale) : NULL;
    if (locale && *locale) {
        pthread_mutex_lock(&g_mo_mutex);
        strncpy(g_current_locale, locale, sizeof(g_current_locale) - 1);
        g_current_locale[sizeof(g_current_locale) - 1] = '\0';
        pthread_mutex_unlock(&g_mo_mutex);
        if (!res || strcmp(res, "C") == 0 || strcmp(res, "POSIX") == 0) {
            return (char *)locale;
        }
    }
    return res ? res : (char *)"C.UTF-8";
}

/* ========================================================================= */
/* 4. Subprocess Execution Redirection (SELinux W^X Compliance)              */
/* ========================================================================= */

typedef int (*real_execve_t)(const char *, char *const [], char *const []);
static real_execve_t sys_execve = NULL;

__attribute__((visibility("default")))
int execve(const char *pathname, char *const argv[], char *const envp[]) {
    if (!sys_execve) {
        sys_execve = (real_execve_t)dlsym(RTLD_NEXT, "execve");
    }

    // Defensive check: pathname is declared __attribute__((nonnull)) in <unistd.h>,
    // but in an LD_PRELOAD interposition library, external callers might still pass NULL.
    // Reading through a volatile pointer prevents compilers (Clang/GCC) from warning
    // (-Wpointer-bool-conversion / -Wnonnull-compare) and optimizing away the check.
    const char *volatile safe_pathname = pathname;
    if (!safe_pathname) {
        if (sys_execve) {
            return sys_execve(pathname, argv, envp);
        }
        errno = EFAULT;
        return -1;
    }

    // Check if the path targets the writable app usr/bin directory
    // e.g. /data/data/<pkg>/files/usr/bin/<binary> or /data/user/0/<pkg>/files/usr/bin/<binary>
    const char *bin_dir = "/files/usr/bin/";
    const char *pos = strstr(pathname, bin_dir);
    const char *binary_name = NULL;

    if (pos) {
        binary_name = pos + strlen(bin_dir);
    } else {
        // Also check if pathname is just a plain relative name or in /usr/bin
        const char *slash = strrchr(pathname, '/');
        if (slash) {
            binary_name = slash + 1;
        } else {
            binary_name = pathname;
        }
    }

    // Attempt to redirect to Android's executable nativeLibraryDir
    // Android packages executables as lib<name>.so (or lib<name_with_underscores>.so)
    char fallback_dir[512];
    const char *native_lib_dir = getenv("ANDROID_APP_LIB_DIR");
    if (!native_lib_dir || !*native_lib_dir) {
        // Fallback to searching first component in LD_LIBRARY_PATH
        const char *ld_path = getenv("LD_LIBRARY_PATH");
        if (ld_path && *ld_path) {
            const char *colon = strchr(ld_path, ':');
            size_t len = colon ? (size_t)(colon - ld_path) : strlen(ld_path);
            if (len < sizeof(fallback_dir)) {
                memcpy(fallback_dir, ld_path, len);
                fallback_dir[len] = '\0';
                native_lib_dir = fallback_dir;
            }
        }
    }

    if (native_lib_dir && *native_lib_dir && binary_name && *binary_name) {
        // Convert dashes to underscores for the lib name, e.g. gtk3-demo -> libgtk3_demo.so
        char normalized_bin[128];
        size_t blen = strlen(binary_name);
        if (blen < sizeof(normalized_bin)) {
            for (size_t i = 0; i < blen; i++) {
                normalized_bin[i] = (binary_name[i] == '-') ? '_' : binary_name[i];
            }
            normalized_bin[blen] = '\0';

            char candidate_path[1024];
            // 1. Try native_lib_dir/lib<normalized>.so
            snprintf(candidate_path, sizeof(candidate_path), "%s/lib%s.so", native_lib_dir, normalized_bin);
            if (access(candidate_path, X_OK) == 0) {
                return sys_execve ? sys_execve(candidate_path, argv, envp) : -1;
            }

            // 2. Try native_lib_dir/lib<original>.so
            snprintf(candidate_path, sizeof(candidate_path), "%s/lib%s.so", native_lib_dir, binary_name);
            if (access(candidate_path, X_OK) == 0) {
                return sys_execve ? sys_execve(candidate_path, argv, envp) : -1;
            }
        }
    }

    if (sys_execve) {
        return sys_execve(pathname, argv, envp);
    }
    errno = ENOSYS;
    return -1;
}

/* ========================================================================= */
/* 6. XML Creator Tag Interception (AOURNALPP_CREATOR_TAG)                   */
/* ========================================================================= */

typedef int (*real_gzwrite_t)(void *, const void *, unsigned int);
static real_gzwrite_t real_gzwrite = NULL;
static __thread int saw_creator_attr = 0;

__attribute__((visibility("default")))
int gzwrite(void *file, const void *buf, unsigned int len) {
    if (!real_gzwrite) {
        real_gzwrite = (real_gzwrite_t)dlsym(RTLD_NEXT, "gzwrite");
    }
    if (!real_gzwrite) return -1;

    if (buf && len > 0) {
        const char *dev = getenv("AOURNALPP_DEVICE_NAME");
        const char *tag = getenv("AOURNALPP_CREATOR_TAG");
        if ((dev && *dev) || (tag && *tag)) {
            // Strictly detect the exact sequence from XmlNode::writeAttributes:
            // Step 1: Attribute name: "creator" (len = 7)
            // Step 2: Equals & opening quote: "=\"" (len = 2)
            // Step 3: Default value starting with "xournalpp"
            if (len == 7 && memcmp(buf, "creator", 7) == 0) {
                saw_creator_attr = 1;
                return real_gzwrite(file, buf, len);
            } else if (saw_creator_attr == 1 && len == 2 && memcmp(buf, "=\"", 2) == 0) {
                saw_creator_attr = 2;
                return real_gzwrite(file, buf, len);
            } else if (saw_creator_attr == 2) {
                saw_creator_attr = 0;
                if (len >= 9 && memcmp(buf, "xournalpp", 9) == 0) {
                    if (dev && *dev) {
                        char formatted[256];
                        int suffix_len = (len > 9) ? (int)(len - 9) : 0;
                        int n = snprintf(
                            formatted,
                            sizeof(formatted),
                            "Xournal++%.*s (%s)",
                            suffix_len,
                            (const char *)buf + 9,
                            dev
                        );
                        if (n > 0) {
                            unsigned int write_len = (unsigned int)((size_t)n < sizeof(formatted) ? (size_t)n : sizeof(formatted) - 1);
                            int res = real_gzwrite(file, formatted, write_len);
                            if (res == (int)write_len) {
                                return (int)len; // Return expected original len to satisfy caller
                            }
                            return res;
                        }
                    } else if (tag && *tag) {
                        unsigned int tag_len = (unsigned int)strlen(tag);
                        int res = real_gzwrite(file, tag, tag_len);
                        if (res == (int)tag_len) {
                            return (int)len; // Return expected original len to satisfy caller
                        }
                        return res;
                    }
                }
            } else {
                saw_creator_attr = 0;
            }
        }
    }

    return real_gzwrite(file, buf, len);
}

/* ========================================================================= */
/* X11 Unix Domain Socket Redirect for -nolisten tcp                         */
/* ========================================================================= */

typedef int (*real_connect_t)(int, const struct sockaddr *, socklen_t);
static real_connect_t sys_connect = NULL;

static int match_x11_socket_prefix(
    const char *path,
    size_t len,
    const char **out_suffix,
    size_t *out_suffix_len
) {
    static const char *const prefixes[] = {
        "/data/local/tmp/.X11-unix/X",
        "/tmp/.X11-unix/X",
        "/data/data/com.termux/files/usr/tmp/.X11-unix/X",
    };
    for (size_t i = 0; i < sizeof(prefixes) / sizeof(prefixes[0]); i++) {
        size_t plen = strlen(prefixes[i]);
        if (len > plen && memcmp(path, prefixes[i], plen) == 0) {
            *out_suffix = path + plen;
            *out_suffix_len = len - plen;
            return 1;
        }
    }
    return 0;
}

__attribute__((visibility("default")))
int connect(int sockfd, const struct sockaddr *addr, socklen_t addrlen) {
    if (!sys_connect) {
        sys_connect = (real_connect_t)dlsym(RTLD_NEXT, "connect");
    }
    if (!sys_connect) {
        errno = ENOSYS;
        return -1;
    }

    if (addr && addrlen > (socklen_t)offsetof(struct sockaddr_un, sun_path) &&
        addr->sa_family == AF_UNIX) {
        const struct sockaddr_un *un = (const struct sockaddr_un *)addr;
        size_t sun_len = (size_t)addrlen - offsetof(struct sockaddr_un, sun_path);
        if (sun_len > sizeof(un->sun_path)) {
            sun_len = sizeof(un->sun_path);
        }

        int is_abstract = (sun_len > 1 && un->sun_path[0] == '\0');
        const char *raw_path = is_abstract ? &un->sun_path[1] : un->sun_path;
        size_t raw_len = is_abstract ? (sun_len - 1) : strnlen(un->sun_path, sun_len);

        const char *suffix = NULL;
        size_t suffix_len = 0;
        if (match_x11_socket_prefix(raw_path, raw_len, &suffix, &suffix_len)) {
            const char *tmpdir = getenv("TMPDIR");
            if (tmpdir && *tmpdir) {
                size_t tmp_len = strlen(tmpdir);
                while (tmp_len > 1 && tmpdir[tmp_len - 1] == '/') {
                    tmp_len--;
                }

                struct sockaddr_un rewritten;
                memset(&rewritten, 0, sizeof(rewritten));
                rewritten.sun_family = AF_UNIX;

                char *dst = is_abstract ? &rewritten.sun_path[1] : rewritten.sun_path;
                size_t dst_cap = sizeof(rewritten.sun_path) - (is_abstract ? 1 : 0);

                // Format: "<tmpdir>/.X11-unix/X<suffix>"
                static const char mid[] = "/.X11-unix/X";
                size_t mid_len = sizeof(mid) - 1;
                size_t total = tmp_len + mid_len + suffix_len;

                // Abstract socket: exact length (no NUL). Filesystem socket: include NUL.
                if (total > 0 && total + (is_abstract ? 0 : 1) <= dst_cap) {
                    memcpy(dst, tmpdir, tmp_len);
                    memcpy(dst + tmp_len, mid, mid_len);
                    memcpy(dst + tmp_len + mid_len, suffix, suffix_len);
                    socklen_t new_len = (socklen_t)(
                        offsetof(struct sockaddr_un, sun_path) +
                        (is_abstract ? 1 : 0) +
                        total +
                        (is_abstract ? 0 : 1)
                    );
                    return sys_connect(sockfd, (const struct sockaddr *)&rewritten, new_len);
                }
            }
        }
    }

    return sys_connect(sockfd, addr, addrlen);
}

/* ========================================================================= */
/* 7. Audio Recording Vorbis Comment Tagging (ADR 0023)                      */
/* ========================================================================= */

#define AOURNAL_SFM_WRITE       0x20
#define AOURNAL_SF_STR_TITLE    0x01
#define AOURNAL_SF_STR_SOFTWARE 0x03
#define AOURNAL_SF_STR_COMMENT  0x05
#define AOURNAL_SFC_SET_VBR_ENCODING_QUALITY 0x1300

typedef void *(*real_sf_open_t)(const char *, int, void *);
typedef int (*real_sf_set_string_t)(void *, int, const char *);
typedef int (*real_sf_command_t)(void *, int, void *, int);
static real_sf_open_t sys_sf_open = NULL;
static real_sf_set_string_t sys_sf_set_string = NULL;
static real_sf_command_t sys_sf_command = NULL;

static int parse_audio_quality(const char *raw, double *out_quality) {
    if (!raw || !*raw || !out_quality) return 0;
    char *end = NULL;
    double val = strtod(raw, &end);
    if (end == raw || !isfinite(val)) return 0;
    if (val < 0.0) val = 0.0;
    if (val > 1.0) val = 1.0;
    *out_quality = val;
    return 1;
}

static int read_configured_audio_quality(double *out_quality) {
    char buf[64];
    const char *q_file = getenv("AOURNALPP_AUDIO_QUALITY_FILE");
    if (q_file && *q_file) {
        int fd = open(q_file, O_RDONLY | O_CLOEXEC);
        if (fd >= 0) {
            ssize_t n = read(fd, buf, sizeof(buf) - 1);
            close(fd);
            if (n > 0) {
                buf[n] = '\0';
                if (parse_audio_quality(buf, out_quality)) return 1;
            }
        }
    }
    const char *q_env = getenv("AOURNALPP_AUDIO_QUALITY");
    return parse_audio_quality(q_env, out_quality);
}

static int has_ogg_extension(const char *path) {
    if (!path) return 0;
    size_t len = strlen(path);
    if (len < 4) return 0;
    const char *ext = path + len - 4;
    return (ext[0] == '.' &&
            (ext[1] == 'o' || ext[1] == 'O') &&
            (ext[2] == 'g' || ext[2] == 'G') &&
            (ext[3] == 'g' || ext[3] == 'G'));
}

static size_t read_active_note_rel_path(char *out_buf, size_t out_cap) {
    if (!out_buf || out_cap < 2) return 0;
    out_buf[0] = '\0';

    const char *tag_file = getenv("AOURNALPP_ACTIVE_NOTE_FILE");
    if (!tag_file || !*tag_file) return 0;

    int fd = open(tag_file, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return 0;

    ssize_t n = read(fd, out_buf, out_cap - 1);
    close(fd);
    if (n <= 0) {
        out_buf[0] = '\0';
        return 0;
    }
    out_buf[n] = '\0';

    /* Trim trailing newlines/carriage returns/spaces */
    size_t len = (size_t)n;
    while (len > 0 && (out_buf[len - 1] == '\n' || out_buf[len - 1] == '\r' ||
                       out_buf[len - 1] == ' '  || out_buf[len - 1] == '\t')) {
        out_buf[--len] = '\0';
    }
    return len;
}

__attribute__((visibility("default")))
void *sf_open(const char *path, int mode, void *sfinfo) {
    if (!sys_sf_open) {
        sys_sf_open = (real_sf_open_t)dlsym(RTLD_NEXT, "sf_open");
    }
    if (!sys_sf_open) {
        return NULL;
    }

    void *sf = sys_sf_open(path, mode, sfinfo);
    if (!sf) {
        return NULL;
    }

    if (mode == AOURNAL_SFM_WRITE && has_ogg_extension(path)) {
        double vbr_quality = 0.0;
        if (read_configured_audio_quality(&vbr_quality)) {
            if (!sys_sf_command) {
                sys_sf_command = (real_sf_command_t)dlsym(RTLD_NEXT, "sf_command");
            }
            if (sys_sf_command) {
                sys_sf_command(sf, AOURNAL_SFC_SET_VBR_ENCODING_QUALITY, &vbr_quality, (int)sizeof(vbr_quality));
            }
        }

        if (!sys_sf_set_string) {
            sys_sf_set_string = (real_sf_set_string_t)dlsym(RTLD_NEXT, "sf_set_string");
        }
        if (sys_sf_set_string) {
            sys_sf_set_string(sf, AOURNAL_SF_STR_SOFTWARE, "Aournal++");

            char rel_path[1024];
            if (read_active_note_rel_path(rel_path, sizeof(rel_path)) > 0) {
                sys_sf_set_string(sf, AOURNAL_SF_STR_TITLE, rel_path);
                sys_sf_set_string(sf, AOURNAL_SF_STR_COMMENT, rel_path);
            }
        }
    }

    return sf;
}

