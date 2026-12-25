#include <X11/Xatom.h>
#include <X11/Xlib.h>
#include <X11/Xutil.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <poll.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <time.h>
#include <unistd.h>

static int ignore_x_errors(Display *dpy, XErrorEvent *err) {
  (void)dpy;
  (void)err;
  // Suppress asynchronous BadWindow / BadDrawable errors when dialogs close
  return 0;
}

static char last_emitted_title[1024] = "";

static Atom net_wm_name = None;
static Atom net_wm_visible_name = None;
static Atom net_wm_window_type = None;
static Atom net_wm_window_type_normal = None;
static Atom net_wm_window_type_dialog = None;
static Atom net_wm_window_type_utility = None;
static Atom net_wm_window_type_toolbar = None;
static Atom net_wm_window_type_menu = None;
static Atom net_wm_window_type_dropdown_menu = None;
static Atom net_wm_window_type_popup_menu = None;
static Atom net_wm_window_type_tooltip = None;
static Atom net_wm_window_type_notification = None;
static Atom net_wm_window_type_combo = None;
static Atom net_wm_window_type_dnd = None;
static Atom net_wm_window_type_splash = None;
static Atom net_wm_window_type_dock = None;
static Atom net_wm_window_type_desktop = None;
static Atom net_active = None;
static Atom net_client_list = None;
static Atom net_client_list_stacking = None;
static Atom net_wm_state = None;
static Atom net_wm_state_modal = None;
static Atom net_wm_state_maximized_vert = None;
static Atom net_wm_state_maximized_horz = None;
static Atom net_moveresize_window = None;
static Atom motif_wm_hints = None;
static Atom ob_wm_state_undecorated = None;

static void init_atoms(Display *dpy) {
  net_wm_name = XInternAtom(dpy, "_NET_WM_NAME", False);
  net_wm_visible_name = XInternAtom(dpy, "_NET_WM_VISIBLE_NAME", False);
  net_wm_window_type = XInternAtom(dpy, "_NET_WM_WINDOW_TYPE", False);
  net_wm_window_type_normal =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_NORMAL", False);
  net_wm_window_type_dialog =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_DIALOG", False);
  net_wm_window_type_utility =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_UTILITY", False);
  net_wm_window_type_toolbar =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_TOOLBAR", False);
  net_wm_window_type_menu = XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_MENU", False);
  net_wm_window_type_dropdown_menu =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_DROPDOWN_MENU", False);
  net_wm_window_type_popup_menu =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_POPUP_MENU", False);
  net_wm_window_type_tooltip =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_TOOLTIP", False);
  net_wm_window_type_notification =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_NOTIFICATION", False);
  net_wm_window_type_combo =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_COMBO", False);
  net_wm_window_type_dnd = XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_DND", False);
  net_wm_window_type_splash =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_SPLASH", False);
  net_wm_window_type_dock = XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_DOCK", False);
  net_wm_window_type_desktop =
      XInternAtom(dpy, "_NET_WM_WINDOW_TYPE_DESKTOP", False);
  net_active = XInternAtom(dpy, "_NET_ACTIVE_WINDOW", False);
  net_client_list = XInternAtom(dpy, "_NET_CLIENT_LIST", False);
  net_client_list_stacking =
      XInternAtom(dpy, "_NET_CLIENT_LIST_STACKING", False);
  net_wm_state = XInternAtom(dpy, "_NET_WM_STATE", False);
  net_wm_state_modal = XInternAtom(dpy, "_NET_WM_STATE_MODAL", False);
  net_wm_state_maximized_vert =
      XInternAtom(dpy, "_NET_WM_STATE_MAXIMIZED_VERT", False);
  net_wm_state_maximized_horz =
      XInternAtom(dpy, "_NET_WM_STATE_MAXIMIZED_HORZ", False);
  net_moveresize_window = XInternAtom(dpy, "_NET_MOVERESIZE_WINDOW", False);
  motif_wm_hints = XInternAtom(dpy, "_MOTIF_WM_HINTS", False);
  ob_wm_state_undecorated = XInternAtom(dpy, "_OB_WM_STATE_UNDECORATED", False);
}

static char *case_str_search(const char *haystack, const char *needle) {
  if (!haystack || !needle)
    return NULL;
  size_t needle_len = strlen(needle);
  if (needle_len == 0)
    return (char *)haystack;
  while (*haystack) {
    if (strncasecmp(haystack, needle, needle_len) == 0) {
      return (char *)haystack;
    }
    haystack++;
  }
  return NULL;
}

static char *get_window_title(Display *dpy, Window w) {
  if (!dpy || !w || w == DefaultRootWindow(dpy))
    return NULL;

  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;
  char *title = NULL;

  // 1. Try _NET_WM_NAME (UTF-8)
  if (net_wm_name != None &&
      XGetWindowProperty(dpy, w, net_wm_name, 0, 1024, False, AnyPropertyType,
                         &type, &format, &nitems, &bytes_after,
                         &prop) == Success &&
      prop) {
    if (format == 8 && nitems > 0 && prop[0] != '\0') {
      char *buf = (char *)malloc(nitems + 1);
      if (buf) {
        memcpy(buf, prop, nitems);
        buf[nitems] = '\0';
        title = buf;
      }
    }
    XFree(prop);
    if (title)
      return title;
  }

  // 2. Try _NET_WM_VISIBLE_NAME
  if (net_wm_visible_name != None &&
      XGetWindowProperty(dpy, w, net_wm_visible_name, 0, 1024, False,
                         AnyPropertyType, &type, &format, &nitems, &bytes_after,
                         &prop) == Success &&
      prop) {
    if (format == 8 && nitems > 0 && prop[0] != '\0') {
      char *buf = (char *)malloc(nitems + 1);
      if (buf) {
        memcpy(buf, prop, nitems);
        buf[nitems] = '\0';
        title = buf;
      }
    }
    XFree(prop);
    if (title)
      return title;
  }

  // 3. Fallback to standard WM_NAME
  char *name = NULL;
  if (XFetchName(dpy, w, &name) > 0 && name && name[0] != '\0') {
    title = strdup(name);
    XFree(name);
    return title;
  }

  return NULL;
}

static int is_transient_window(Display *dpy, Window w) {
  Window prop_w = None;
  if (XGetTransientForHint(dpy, w, &prop_w) != 0 && prop_w != None &&
      prop_w != DefaultRootWindow(dpy)) {
    return 1;
  }
  return 0;
}

static int is_dialog_or_non_document_window_type(Display *dpy, Window w) {
  if (net_wm_window_type == None)
    return 0;

  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;

  if (XGetWindowProperty(dpy, w, net_wm_window_type, 0, 32, False, XA_ATOM,
                         &type, &format, &nitems, &bytes_after,
                         &prop) == Success &&
      prop) {
    if (type == XA_ATOM && format == 32) {
      Atom *atoms = (Atom *)prop;
      for (unsigned long i = 0; i < nitems; i++) {
        Atom a = atoms[i];
        if (a == net_wm_window_type_dialog || a == net_wm_window_type_utility ||
            a == net_wm_window_type_toolbar || a == net_wm_window_type_menu ||
            a == net_wm_window_type_dropdown_menu ||
            a == net_wm_window_type_popup_menu ||
            a == net_wm_window_type_tooltip ||
            a == net_wm_window_type_notification ||
            a == net_wm_window_type_combo || a == net_wm_window_type_dnd ||
            a == net_wm_window_type_splash || a == net_wm_window_type_dock ||
            a == net_wm_window_type_desktop) {
          XFree(prop);
          return 1;
        }
      }
    }
    XFree(prop);
  }
  return 0;
}

static int is_dialog_or_ignored_title(const char *title) {
  if (!title || title[0] == '\0')
    return 1;

  // Skip leading asterisks and whitespace
  const char *p = title;
  while (*p == '*' || isspace((unsigned char)*p))
    p++;
  if (*p == '\0')
    return 1;

  // Invariant: In Xournal++, every valid document/notebook window title ends with or contains
  // "- Xournal++" across all locales (e.g. "<filename> - Xournal++" or "[autosaved] <filename> - Xournal++").
  // Any window whose title lacks "- xournal++" is an auxiliary/dialog window across all locales
  // (e.g. Preferences, "Einstellungen", "Préférences", "設定", Customize Toolbars, About, etc.).
  if (case_str_search(p, "- xournal++") == NULL) {
    return 1;
  }

  // Substring / prefix checks
  if (case_str_search(p, "preferences") != NULL &&
      case_str_search(p, ".xopp") == NULL)
    return 1;
  if (case_str_search(p, "about xournal++") != NULL)
    return 1;
  if (case_str_search(p, "plugin manager") != NULL)
    return 1;
  if (case_str_search(p, "font selection") != NULL)
    return 1;
  if (case_str_search(p, "color selection") != NULL)
    return 1;
  if (case_str_search(p, "page background") != NULL)
    return 1;
  if (case_str_search(p, "save changes") != NULL)
    return 1;
  if (case_str_search(p, "error saving") != NULL)
    return 1;
  if (case_str_search(p, "error loading") != NULL)
    return 1;

  return 0;
}

static int is_xournalpp_window(Display *dpy, Window w) {
  XClassHint ch;
  memset(&ch, 0, sizeof(ch));
  int match = 0;
  if (XGetClassHint(dpy, w, &ch)) {
    if (ch.res_name && (strcasecmp(ch.res_name, "xournalpp") == 0 ||
                        strcasecmp(ch.res_name, "xopp") == 0 ||
                        case_str_search(ch.res_name, "xournal") != NULL)) {
      match = 1;
    } else if (ch.res_class &&
               (strcasecmp(ch.res_class, "xournalpp") == 0 ||
                strcasecmp(ch.res_class, "xopp") == 0 ||
                case_str_search(ch.res_class, "xournal") != NULL)) {
      match = 1;
    }
    if (ch.res_name)
      XFree(ch.res_name);
    if (ch.res_class)
      XFree(ch.res_class);
  }
  return match;
}

static int score_candidate_window(Display *dpy, Window w, char **out_title) {
  *out_title = NULL;
  if (!dpy || !w || w == DefaultRootWindow(dpy))
    return -1;

  if (is_transient_window(dpy, w))
    return -1;
  if (is_dialog_or_non_document_window_type(dpy, w))
    return -1;

  char *title = get_window_title(dpy, w);
  if (!title || title[0] == '\0') {
    if (title)
      free(title);
    return -1;
  }

  if (is_dialog_or_ignored_title(title)) {
    free(title);
    return -1;
  }

  int score = 10;
  int is_xopp = is_xournalpp_window(dpy, w);
  if (is_xopp)
    score += 30;

  // Check if title contains standard Xournal++ app suffix: "- Xournal++"
  if (case_str_search(title, "- xournal++") != NULL) {
    score += 100;
  }
  if (case_str_search(title, "[autosaved]") != NULL) {
    score += 20;
  }

  *out_title = title;
  return score;
}

static void scan_window_tree(Display *dpy, Window w, int *best_score,
                             char **best_title) {
  if (!dpy || !w)
    return;

  XSelectInput(dpy, w,
               PropertyChangeMask | StructureNotifyMask |
                   SubstructureNotifyMask);

  char *title = NULL;
  int score = score_candidate_window(dpy, w, &title);
  if (score > *best_score && title != NULL) {
    if (*best_title)
      free(*best_title);
    *best_title = title;
    *best_score = score;
  } else {
    if (title)
      free(title);
  }

  Window root_ret, parent_ret, *children = NULL;
  unsigned int nchildren = 0;

  if (XQueryTree(dpy, w, &root_ret, &parent_ret, &children, &nchildren) &&
      children) {
    for (unsigned int i = 0; i < nchildren; i++) {
      scan_window_tree(dpy, children[i], best_score, best_title);
    }
    XFree(children);
  }
}

static void evaluate_and_emit_document_title(Display *dpy, Window root,
                                             Window active_win) {
  if (active_win != None) {
    Window target_doc_win = active_win;
    Window prop_w = None;
    if (XGetTransientForHint(dpy, active_win, &prop_w) != 0 && prop_w != None &&
        prop_w != root) {
      target_doc_win = prop_w;
    }

    char *active_title = NULL;
    int score = score_candidate_window(dpy, target_doc_win, &active_title);
    if (score > 0 && active_title != NULL) {
      if (strcmp(last_emitted_title, active_title) != 0) {
        snprintf(last_emitted_title, sizeof(last_emitted_title), "%s",
                 active_title);
        printf("TITLE:%s\n", active_title);
        fflush(stdout);
      }
      free(active_title);
      return;
    }
    if (active_title)
      free(active_title);
  }

  // Only fallback to scanning window tree on initial startup if NO title was
  // ever established
  if (last_emitted_title[0] != '\0') {
    return;
  }

  int best_score = -1;
  char *best_title = NULL;

  scan_window_tree(dpy, root, &best_score, &best_title);

  if (best_title != NULL && best_score > 0) {
    if (strcmp(last_emitted_title, best_title) != 0) {
      snprintf(last_emitted_title, sizeof(last_emitted_title), "%s",
               best_title);
      printf("TITLE:%s\n", best_title);
      fflush(stdout);
    }
    free(best_title);
  }
}

static int is_modal_state(Display *dpy, Window w) {
  if (net_wm_state == None || net_wm_state_modal == None)
    return 0;
  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;
  int modal = 0;
  if (XGetWindowProperty(dpy, w, net_wm_state, 0, 32, False, XA_ATOM, &type,
                         &format, &nitems, &bytes_after, &prop) == Success &&
      prop) {
    if (type == XA_ATOM && format == 32) {
      Atom *atoms = (Atom *)prop;
      for (unsigned long i = 0; i < nitems; i++) {
        if (atoms[i] == net_wm_state_modal) {
          modal = 1;
          break;
        }
      }
    }
    XFree(prop);
  }
  return modal;
}

static int is_tooltip_window(Display *dpy, Window w) {
  XWindowAttributes attr;
  if (XGetWindowAttributes(dpy, w, &attr)) {
    // Tooltips and menus in X11/GTK are override-redirect windows
    if (attr.override_redirect)
      return 1;
  }
  if (net_wm_window_type != None) {
    Atom type;
    int format;
    unsigned long nitems = 0, bytes_after = 0;
    unsigned char *prop = NULL;
    if (XGetWindowProperty(dpy, w, net_wm_window_type, 0, 32, False, XA_ATOM,
                           &type, &format, &nitems, &bytes_after,
                           &prop) == Success &&
        prop) {
      if (type == XA_ATOM && format == 32) {
        Atom *atoms = (Atom *)prop;
        for (unsigned long i = 0; i < nitems; i++) {
          if (atoms[i] == net_wm_window_type_tooltip ||
              atoms[i] == net_wm_window_type_notification ||
              atoms[i] == net_wm_window_type_popup_menu ||
              atoms[i] == net_wm_window_type_dropdown_menu ||
              atoms[i] == net_wm_window_type_dnd) {
            XFree(prop);
            return 1;
          }
        }
      }
      XFree(prop);
    }
  }
  return 0;
}

static int is_viewable_managed_xournal_window(Display *dpy, Window w) {
  if (!dpy || !w || w == DefaultRootWindow(dpy))
    return 0;
  XWindowAttributes attr;
  if (!XGetWindowAttributes(dpy, w, &attr))
    return 0;
  if (attr.map_state != IsViewable)
    return 0;
  if (attr.override_redirect)
    return 0; // Filter out tooltips, menus, popups
  if (!is_xournalpp_window(dpy, w))
    return 0;
  if (is_tooltip_window(dpy, w))
    return 0;
  return 1;
}

static int is_dialog_window(Display *dpy, Window w) {
  if (is_transient_window(dpy, w))
    return 1;
  if (is_modal_state(dpy, w))
    return 1;

  // Check _NET_WM_WINDOW_TYPE
  if (net_wm_window_type != None) {
    Atom type;
    int format;
    unsigned long nitems = 0, bytes_after = 0;
    unsigned char *prop = NULL;
    if (XGetWindowProperty(dpy, w, net_wm_window_type, 0, 32, False, XA_ATOM,
                           &type, &format, &nitems, &bytes_after,
                           &prop) == Success &&
        prop) {
      if (type == XA_ATOM && format == 32) {
        Atom *atoms = (Atom *)prop;
        for (unsigned long i = 0; i < nitems; i++) {
          if (atoms[i] == net_wm_window_type_dialog ||
              atoms[i] == net_wm_window_type_utility ||
              atoms[i] == net_wm_window_type_splash) {
            XFree(prop);
            return 1;
          }
        }
      }
      XFree(prop);
    }
  }

  char *title = get_window_title(dpy, w);
  if (!title || title[0] == '\0') {
    if (title)
      free(title);
    // Window lacks a title.
    return 1;
  }

  int d = is_dialog_or_ignored_title(title);
  free(title);
  return d;
}

static void query_managed_xournal_windows(Display *dpy, Window root,
                                          Window *out_main, int *out_main_count,
                                          Window *out_dialogs,
                                          int *out_dialog_count,
                                          int max_windows) {
  *out_main_count = 0;
  *out_dialog_count = 0;

  Window candidate_windows[64];
  int candidate_count = 0;

  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;

  if (net_client_list != None &&
      XGetWindowProperty(dpy, root, net_client_list, 0, 1024, False, XA_WINDOW,
                         &type, &format, &nitems, &bytes_after,
                         &prop) == Success &&
      prop) {
    if (type == XA_WINDOW && format == 32 && nitems > 0) {
      Window *clients = (Window *)prop;
      for (unsigned long i = 0; i < nitems && candidate_count < 64; i++) {
        Window w = clients[i];
        if (is_viewable_managed_xournal_window(dpy, w)) {
          candidate_windows[candidate_count++] = w;
        }
      }
    }
    XFree(prop);
  }

  if (candidate_count == 0) {
    Window root_ret, parent_ret, *children = NULL;
    unsigned int nchildren = 0;
    if (XQueryTree(dpy, root, &root_ret, &parent_ret, &children, &nchildren) &&
        children) {
      for (unsigned int i = 0; i < nchildren && candidate_count < 64; i++) {
        Window w = children[i];
        if (is_viewable_managed_xournal_window(dpy, w)) {
          candidate_windows[candidate_count++] = w;
        }
      }
      XFree(children);
    }
  }

  if (candidate_count == 0)
    return;

  // Classify candidate windows: document windows vs dialogs/prompts
  for (int i = 0; i < candidate_count; i++) {
    Window w = candidate_windows[i];
    if (is_dialog_window(dpy, w)) {
      if (*out_dialog_count < max_windows) {
        out_dialogs[(*out_dialog_count)++] = w;
      }
    } else {
      char *title = NULL;
      int score = score_candidate_window(dpy, w, &title);
      if (title)
        free(title);
      if (score > 0) {
        // Legitimate document window (including multi-window sessions)
        if (*out_main_count < max_windows) {
          out_main[(*out_main_count)++] = w;
        }
      } else {
        // Managed window lacking document characteristics -> prompt/dialog
        if (*out_dialog_count < max_windows) {
          out_dialogs[(*out_dialog_count)++] = w;
        }
      }
    }
  }
}

static int last_emitted_dialog_count = -1;
static char last_emitted_prompt[1024] = "";
static char last_emitted_windows_buffer[4096] = "";
static Window last_selected_active_window = None;
static Window last_active_document_window = None;

static Window subscribed_windows[128];
static int subscribed_window_count = 0;

static void ensure_window_subscribed(Display *dpy, Window w) {
  if (!dpy || w == None)
    return;
  for (int i = 0; i < subscribed_window_count; i++) {
    if (subscribed_windows[i] == w)
      return;
  }
  XSelectInput(dpy, w, PropertyChangeMask | StructureNotifyMask);
  if (subscribed_window_count < 128) {
    subscribed_windows[subscribed_window_count++] = w;
  }
}

static void prune_subscribed_window(Window w) {
  for (int i = 0; i < subscribed_window_count; i++) {
    if (subscribed_windows[i] == w) {
      subscribed_windows[i] = subscribed_windows[--subscribed_window_count];
      return;
    }
  }
}

static Window get_active_window_prop(Display *dpy, Window root) {
  Window active_win = None;
  if (net_active != None) {
    Atom actual_type;
    int actual_format;
    unsigned long nitems = 0, bytes_after = 0;
    unsigned char *prop = NULL;
    if (XGetWindowProperty(dpy, root, net_active, 0, 1, False, XA_WINDOW,
                           &actual_type, &actual_format, &nitems, &bytes_after,
                           &prop) == Success &&
        prop) {
      if (actual_type == XA_WINDOW && actual_format == 32 && nitems > 0) {
        active_win = *((Window *)prop);
      }
      XFree(prop);
    }
  }
  return active_win;
}

static int query_stacking_list(Display *dpy, Window root, Window *out_stack,
                               int max_count) {
  Atom list_atom = (net_client_list_stacking != None) ? net_client_list_stacking
                                                      : net_client_list;
  if (list_atom == None)
    return 0;
  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;
  int count = 0;
  if (XGetWindowProperty(dpy, root, list_atom, 0, 1024, False, XA_WINDOW, &type,
                         &format, &nitems, &bytes_after, &prop) == Success &&
      prop) {
    if (type == XA_WINDOW && format == 32 && nitems > 0) {
      Window *clients = (Window *)prop;
      for (unsigned long i = 0; i < nitems && count < max_count; i++) {
        if (is_viewable_managed_xournal_window(dpy, clients[i])) {
          out_stack[count++] = clients[i];
        }
      }
    }
    XFree(prop);
  }
  return count;
}

static void evaluate_and_emit_status(Display *dpy, Window root) {
  // Determine currently active window first
  Window active_win = get_active_window_prop(dpy, root);

  Window main_wins[64];
  Window dialog_wins[64];
  int main_count = 0, dialog_count = 0;
  query_managed_xournal_windows(dpy, root, main_wins, &main_count, dialog_wins,
                                &dialog_count, 64);

  // Subscribe to property & structure events on ALL managed document windows
  for (int i = 0; i < main_count; i++) {
    ensure_window_subscribed(dpy, main_wins[i]);
  }

  // Track last active document window independently of dialogs
  if (active_win != None) {
    int is_main = 0;
    for (int i = 0; i < main_count; i++) {
      if (main_wins[i] == active_win) {
        is_main = 1;
        last_active_document_window = active_win;
        break;
      }
    }
    if (!is_main) {
      Window transient_parent = None;
      if (XGetTransientForHint(dpy, active_win, &transient_parent) != 0 &&
          transient_parent != None && transient_parent != root) {
        for (int i = 0; i < main_count; i++) {
          if (main_wins[i] == transient_parent) {
            last_active_document_window = transient_parent;
            break;
          }
        }
      }
    }
  }

  // If active_win is temporarily None mid-transition in Openbox, retain last
  // known active window
  if (active_win == None && last_selected_active_window != None &&
      main_count > 0) {
    for (int i = 0; i < main_count; i++) {
      if (main_wins[i] == last_selected_active_window) {
        active_win = last_selected_active_window;
        break;
      }
    }
  }

  if (active_win != None && active_win != last_selected_active_window) {
    last_selected_active_window = active_win;
    ensure_window_subscribed(dpy, active_win);
  }

  char windows_buf[4096];
  int offset = snprintf(windows_buf, sizeof(windows_buf), "WINDOWS:%lu|",
                        (unsigned long)active_win);
  for (int i = 0; i < main_count; i++) {
    char *title = get_window_title(dpy, main_wins[i]);
    const char *clean_title = title ? title : "Untitled";
    int written = snprintf(windows_buf + offset, sizeof(windows_buf) - offset,
                           "%lu:%s%s", (unsigned long)main_wins[i], clean_title,
                           (i < main_count - 1) ? "|" : "");
    if (title)
      free(title);
    if (written > 0 && offset + written < (int)sizeof(windows_buf)) {
      offset += written;
    } else {
      break;
    }
  }

  if (strcmp(windows_buf, last_emitted_windows_buffer) != 0) {
    snprintf(last_emitted_windows_buffer, sizeof(last_emitted_windows_buffer),
             "%s", windows_buf);
    printf("%s\n", windows_buf);
    fflush(stdout);
  }

  evaluate_and_emit_document_title(dpy, root, active_win);

  if (dialog_count != last_emitted_dialog_count) {
    last_emitted_dialog_count = dialog_count;
    printf("DIALOGS:%d\n", dialog_count);
    fflush(stdout);
  }

  char current_prompt[1024] = "";
  if (dialog_count > 0) {
    Window target_dialog = None;
    if (active_win != None) {
      for (int i = 0; i < dialog_count; i++) {
        if (dialog_wins[i] == active_win) {
          target_dialog = active_win;
          break;
        }
      }
    }
    if (target_dialog == None) {
      target_dialog = dialog_wins[dialog_count - 1];
    }
    char *d_title = get_window_title(dpy, target_dialog);
    if (d_title) {
      char *nl = strchr(d_title, '\n');
      if (nl)
        *nl = '\0';
      nl = strchr(d_title, '\r');
      if (nl)
        *nl = '\0';
      char *start = d_title;
      while (isspace((unsigned char)*start))
        start++;
      char *end = start + strlen(start);
      while (end > start && isspace((unsigned char)*(end - 1)))
        end--;
      *end = '\0';

      char *suffix = case_str_search(start, "- xournal++");
      if (suffix) {
        while (suffix > start && isspace((unsigned char)*(suffix - 1)))
          suffix--;
        *suffix = '\0';
      }

      snprintf(current_prompt, sizeof(current_prompt), "%s", start);
      free(d_title);
    }
  }

  if (strcmp(current_prompt, last_emitted_prompt) != 0) {
    snprintf(last_emitted_prompt, sizeof(last_emitted_prompt), "%s",
             current_prompt);
    printf("PROMPT:%s\n", current_prompt);
    fflush(stdout);
  }
}

struct MotifHints {
  unsigned long flags;
  unsigned long functions;
  unsigned long decorations;
  long input_mode;
  unsigned long status;
};

static int is_maximized_state(Display *dpy, Window w) {
  if (net_wm_state == None || net_wm_state_maximized_vert == None)
    return 0;
  Atom type;
  int format;
  unsigned long nitems = 0, bytes_after = 0;
  unsigned char *prop = NULL;
  int max = 0;
  if (XGetWindowProperty(dpy, w, net_wm_state, 0, 32, False, XA_ATOM, &type,
                         &format, &nitems, &bytes_after, &prop) == Success &&
      prop) {
    if (type == XA_ATOM && format == 32) {
      Atom *atoms = (Atom *)prop;
      for (unsigned long i = 0; i < nitems; i++) {
        if (atoms[i] == net_wm_state_maximized_vert ||
            atoms[i] == net_wm_state_maximized_horz) {
          max = 1;
          break;
        }
      }
    }
    XFree(prop);
  }
  return max;
}

static void set_window_maximized_state(Display *dpy, Window root, Window target,
                                       int maximize) {
  if (!dpy || target == None)
    return;
  if (net_wm_state != None && net_wm_state_maximized_vert != None &&
      net_wm_state_maximized_horz != None) {
    XEvent ev;
    memset(&ev, 0, sizeof(ev));
    ev.xclient.type = ClientMessage;
    ev.xclient.window = target;
    ev.xclient.message_type = net_wm_state;
    ev.xclient.format = 32;
    ev.xclient.data.l[0] =
        maximize ? 1 : 0; // 1 = _NET_WM_STATE_ADD, 0 = _NET_WM_STATE_REMOVE
    ev.xclient.data.l[1] = (long)net_wm_state_maximized_vert;
    ev.xclient.data.l[2] = (long)net_wm_state_maximized_horz;
    ev.xclient.data.l[3] = 1; // source indication: normal application
    ev.xclient.data.l[4] = 0;
    XSendEvent(dpy, root, False,
               SubstructureRedirectMask | SubstructureNotifyMask, &ev);
  }
}

static int is_decorated_state(Display *dpy, Window w) {
  if (net_wm_state != None && ob_wm_state_undecorated != None) {
    Atom type;
    int format;
    unsigned long nitems = 0, bytes_after = 0;
    unsigned char *prop = NULL;
    int undecorated = 0;
    if (XGetWindowProperty(dpy, w, net_wm_state, 0, 32, False, XA_ATOM, &type,
                           &format, &nitems, &bytes_after, &prop) == Success &&
        prop) {
      if (type == XA_ATOM && format == 32) {
        Atom *atoms = (Atom *)prop;
        for (unsigned long i = 0; i < nitems; i++) {
          if (atoms[i] == ob_wm_state_undecorated) {
            undecorated = 1;
            break;
          }
        }
      }
      XFree(prop);
    }
    if (undecorated)
      return 0;
  }

  if (motif_wm_hints != None) {
    Atom type;
    int format;
    unsigned long nitems = 0, bytes_after = 0;
    unsigned char *prop = NULL;
    int has_decor = 1;
    if (XGetWindowProperty(dpy, w, motif_wm_hints, 0, 5, False, AnyPropertyType,
                           &type, &format, &nitems, &bytes_after,
                           &prop) == Success &&
        prop) {
      if (format == 32 && nitems >= 3) {
        unsigned long *vals = (unsigned long *)prop;
        if ((vals[0] & 2UL) != 0 && vals[2] == 0) {
          has_decor = 0;
        }
      }
      XFree(prop);
    }
    return has_decor;
  }
  return 1;
}

static long long monotonic_ms(void) {
  struct timespec ts;
  clock_gettime(CLOCK_MONOTONIC, &ts);
  return (long long)ts.tv_sec * 1000LL + (long long)(ts.tv_nsec / 1000000L);
}

static void wait_unmaximize_settled(Display *dpy, Window *wins, int count,
                                    int timeout_ms) {
  if (!dpy || !wins || count <= 0)
    return;
  long long deadline = monotonic_ms() + timeout_ms;
  XFlush(dpy);
  while (monotonic_ms() < deadline) {
    int any_max = 0;
    for (int i = 0; i < count; i++) {
      if (is_maximized_state(dpy, wins[i])) {
        any_max = 1;
        break;
      }
    }
    if (!any_max)
      return;
    usleep(5000); // 5ms bounded poll
  }
}

static Window find_transient_modal_dialog(Display *dpy, Window root,
                                          Window parent) {
  if (!dpy || parent == None)
    return None;
  Window main_wins[64];
  Window dialog_wins[64];
  int main_count = 0, dialog_count = 0;
  query_managed_xournal_windows(dpy, root, main_wins, &main_count, dialog_wins,
                                &dialog_count, 64);
  for (int i = dialog_count - 1; i >= 0; i--) {
    Window dw = dialog_wins[i];
    Window transient = None;
    if (XGetTransientForHint(dpy, dw, &transient) != 0 && transient == parent) {
      return dw;
    }
  }
  return None;
}

static void snap_window_geometry_opts(Display *dpy, Window root, Window target,
                                      int x, int y, int w, int h,
                                      int do_unmaximize, int do_raise) {
  if (!dpy || target == None)
    return;
  if (do_unmaximize && is_maximized_state(dpy, target)) {
    set_window_maximized_state(dpy, root, target, 0);
    wait_unmaximize_settled(dpy, &target, 1, 80);
  }
  int real_w = (w > 0) ? w : 1;
  int real_h = (h > 0) ? h : 1;
  XMoveResizeWindow(dpy, target, x, y, real_w, real_h);
  if (do_raise) {
    XRaiseWindow(dpy, target);
  }
}

static void snap_window_geometry(Display *dpy, Window root, Window target,
                                 int x, int y, int w, int h) {
  snap_window_geometry_opts(dpy, root, target, x, y, w, h, 1, 0);
}

static void set_window_decorations(Display *dpy, Window root, Window target,
                                   int decorated) {
  if (!dpy || target == None)
    return;

  if (net_wm_state != None && ob_wm_state_undecorated != None) {
    XEvent ev;
    memset(&ev, 0, sizeof(ev));
    ev.xclient.type = ClientMessage;
    ev.xclient.window = target;
    ev.xclient.message_type = net_wm_state;
    ev.xclient.format = 32;
    ev.xclient.data.l[0] =
        decorated ? 0 : 1; // 0 = _NET_WM_STATE_REMOVE, 1 = _NET_WM_STATE_ADD
    ev.xclient.data.l[1] = (long)ob_wm_state_undecorated;
    ev.xclient.data.l[2] = 0;
    ev.xclient.data.l[3] = 1;
    ev.xclient.data.l[4] = 0;
    XSendEvent(dpy, root, False,
               SubstructureRedirectMask | SubstructureNotifyMask, &ev);
  }

  if (motif_wm_hints != None) {
    struct MotifHints hints;
    memset(&hints, 0, sizeof(hints));
    hints.flags = 2; // MWM_HINTS_DECORATIONS
    hints.decorations = decorated ? 1 : 0;
    XChangeProperty(dpy, target, motif_wm_hints, motif_wm_hints, 32,
                    PropModeReplace, (unsigned char *)&hints, 5);
  }
}

static void activate_window_wm(Display *dpy, Window root, Window target,
                               int respect_dialogs) {
  if (!dpy || target == None)
    return;
  Window effective = target;
  if (respect_dialogs) {
    Window modal = find_transient_modal_dialog(dpy, root, target);
    if (modal != None) {
      effective = modal;
    }
  }
  if (net_active != None) {
    XEvent ev;
    memset(&ev, 0, sizeof(ev));
    ev.xclient.type = ClientMessage;
    ev.xclient.window = effective;
    ev.xclient.message_type = net_active;
    ev.xclient.format = 32;
    ev.xclient.data.l[0] = 2; // Source = Pager to bypass focus-stealing suppression
    ev.xclient.data.l[1] = CurrentTime;
    XSendEvent(dpy, root, False,
               SubstructureRedirectMask | SubstructureNotifyMask, &ev);
  }
  // Let Openbox handle stacking and input focus atomically without racing raw
  // XSetInputFocus / XRaiseWindow calls.
  XFlush(dpy);
}

static void activate_window(Display *dpy, Window root, Window target) {
  activate_window_wm(dpy, root, target, 1);
}

static void close_window_graceful(Display *dpy, Window target) {
  if (!dpy || target == None)
    return;
  Atom wm_protocols = XInternAtom(dpy, "WM_PROTOCOLS", False);
  Atom wm_delete_window = XInternAtom(dpy, "WM_DELETE_WINDOW", False);
  XEvent ev;
  memset(&ev, 0, sizeof(ev));
  ev.xclient.type = ClientMessage;
  ev.xclient.window = target;
  ev.xclient.message_type = wm_protocols;
  ev.xclient.format = 32;
  ev.xclient.data.l[0] = (long)wm_delete_window;
  ev.xclient.data.l[1] = CurrentTime;
  XSendEvent(dpy, target, False, NoEventMask, &ev);
}

static void process_snap_batch(Display *dpy, Window root,
                               const char *batch_str) {
  if (!batch_str || !*batch_str)
    return;
  char *copy = strdup(batch_str);
  if (!copy)
    return;
  Window batch_windows[32];
  int batch_count = 0;
  char *saveptr = NULL;
  char *token = strtok_r(copy, "|;", &saveptr);
  while (token) {
    while (*token == ' ')
      token++;
    if (*token) {
      unsigned long wid = 0;
      int x = 0, y = 0, w = 0, h = 0;
      if (sscanf(token, "%lu:%d,%d,%d,%d", &wid, &x, &y, &w, &h) == 5 ||
          sscanf(token, "%lu %d %d %d %d", &wid, &x, &y, &w, &h) == 5) {
        if (wid != 0) {
          snap_window_geometry(dpy, root, (Window)wid, x, y, w, h);
          if (batch_count < 32) {
            batch_windows[batch_count++] = (Window)wid;
          }
        }
      }
    }
    token = strtok_r(NULL, "|;", &saveptr);
  }
  free(copy);

  // Legacy v1 SNAP_BATCH: never steal focus away from a window outside the batch
  // (e.g. a fullscreen unassigned 3rd note or an open modal dialog).
  Window current_active = get_active_window_prop(dpy, root);

  int active_in_batch = 0;
  if (current_active != None) {
    for (int i = 0; i < batch_count; i++) {
      if (batch_windows[i] == current_active) {
        active_in_batch = 1;
        break;
      }
    }
  }

  if (active_in_batch && current_active != None) {
    for (int i = batch_count - 1; i >= 0; i--) {
      XRaiseWindow(dpy, batch_windows[i]);
    }
    activate_window_wm(dpy, root, current_active, 1);
  }

  XSync(dpy, False);
}

// ============================================================================
// Binary Wire Protocol v2 (8-byte BE header + u16 length-prefixed UTF-8)
// ============================================================================

#define V2_MAGIC 0xA0
#define V2_VERSION 0x02
#define V2_HEADER_SIZE 8
#define V2_MAX_PAYLOAD 8192

#define V2_MSG_HELLO 0x01
#define V2_MSG_WINDOWS_SNAPSHOT 0x02
#define V2_MSG_DIALOG_STATE 0x03

#define V2_CMD_SNAP_BATCH 0x10
#define V2_CMD_APPLY_WINDOW_STATE 0x11
#define V2_CMD_ACTIVATE 0x12
#define V2_CMD_CLOSE 0x13

#define V2_CAP_NON_STEALING_BATCH 0x01
#define V2_CAP_UNMAXIMIZE_WAIT 0x02
#define V2_CAP_LAST_DOC_ID 0x04
#define V2_CAP_STACKING_LIST 0x08

#define V2_WIN_FLAG_MAXIMIZED 0x01
#define V2_WIN_FLAG_DECORATED 0x02
#define V2_WIN_FLAG_IS_ACTIVE 0x04

#define V2_BATCH_FLAG_RAISE 0x01
#define V2_BATCH_FLAG_UNMAXIMIZE 0x02

#define V2_ACTIVATE_FLAG_RESPECT_DIALOGS 0x01

#define V2_STATE_MODE_FREE 0x00
#define V2_STATE_MODE_MAXIMIZED 0x01
#define V2_STATE_MODE_RECT 0x02

static void put_u16_be(uint8_t *buf, uint16_t v) {
  buf[0] = (uint8_t)((v >> 8) & 0xFF);
  buf[1] = (uint8_t)(v & 0xFF);
}

static void put_u32_be(uint8_t *buf, uint32_t v) {
  buf[0] = (uint8_t)((v >> 24) & 0xFF);
  buf[1] = (uint8_t)((v >> 16) & 0xFF);
  buf[2] = (uint8_t)((v >> 8) & 0xFF);
  buf[3] = (uint8_t)(v & 0xFF);
}

static void put_u64_be(uint8_t *buf, uint64_t v) {
  for (int i = 0; i < 8; i++) {
    buf[i] = (uint8_t)((v >> (56 - i * 8)) & 0xFF);
  }
}

static uint16_t get_u16_be(const uint8_t *buf) {
  return (uint16_t)(((uint16_t)buf[0] << 8) | (uint16_t)buf[1]);
}

static uint32_t get_u32_be(const uint8_t *buf) {
  return ((uint32_t)buf[0] << 24) | ((uint32_t)buf[1] << 16) |
         ((uint32_t)buf[2] << 8) | (uint32_t)buf[3];
}

static int32_t get_i32_be(const uint8_t *buf) {
  return (int32_t)get_u32_be(buf);
}

static uint64_t get_u64_be(const uint8_t *buf) {
  uint64_t v = 0;
  for (int i = 0; i < 8; i++) {
    v = (v << 8) | (uint64_t)buf[i];
  }
  return v;
}

static int write_all_stdout(const uint8_t *data, size_t len) {
  size_t off = 0;
  while (off < len) {
    ssize_t n = write(STDOUT_FILENO, data + off, len - off);
    if (n > 0) {
      off += (size_t)n;
    } else if (n < 0 && errno == EINTR) {
      continue;
    } else {
      return -1;
    }
  }
  return 0;
}

static void emit_v2_frame(uint8_t msg_type, uint8_t flags,
                          const uint8_t *payload, uint32_t payload_len) {
  if (payload_len > V2_MAX_PAYLOAD)
    return;
  uint8_t header[V2_HEADER_SIZE];
  header[0] = V2_MAGIC;
  header[1] = V2_VERSION;
  header[2] = msg_type;
  header[3] = flags;
  put_u32_be(header + 4, payload_len);
  if (write_all_stdout(header, V2_HEADER_SIZE) == 0 && payload_len > 0) {
    write_all_stdout(payload, payload_len);
  }
}

static void emit_v2_hello(void) {
  uint8_t payload[6];
  put_u16_be(payload, 2);
  put_u32_be(payload + 2, V2_CAP_NON_STEALING_BATCH | V2_CAP_UNMAXIMIZE_WAIT |
                              V2_CAP_LAST_DOC_ID | V2_CAP_STACKING_LIST);
  emit_v2_frame(V2_MSG_HELLO, 0, payload, sizeof(payload));
}

static uint8_t last_v2_windows_payload[V2_MAX_PAYLOAD];
static uint32_t last_v2_windows_len = 0;
static int has_last_v2_windows = 0;

static uint8_t last_v2_dialog_payload[V2_MAX_PAYLOAD];
static uint32_t last_v2_dialog_len = 0;
static int has_last_v2_dialog = 0;

static void evaluate_and_emit_status_v2(Display *dpy, Window root) {
  Window active_win = get_active_window_prop(dpy, root);

  Window main_wins[64];
  Window dialog_wins[64];
  int main_count = 0, dialog_count = 0;
  query_managed_xournal_windows(dpy, root, main_wins, &main_count, dialog_wins,
                                &dialog_count, 64);

  for (int i = 0; i < main_count; i++) {
    ensure_window_subscribed(dpy, main_wins[i]);
  }

  if (active_win != None) {
    int is_main = 0;
    for (int i = 0; i < main_count; i++) {
      if (main_wins[i] == active_win) {
        is_main = 1;
        last_active_document_window = active_win;
        break;
      }
    }
    if (!is_main) {
      Window transient_parent = None;
      if (XGetTransientForHint(dpy, active_win, &transient_parent) != 0 &&
          transient_parent != None && transient_parent != root) {
        for (int i = 0; i < main_count; i++) {
          if (main_wins[i] == transient_parent) {
            last_active_document_window = transient_parent;
            break;
          }
        }
      }
    }
  }

  // Retain last active document window only when Openbox temporarily reports None
  if (active_win == None && last_active_document_window != None) {
    for (int i = 0; i < main_count; i++) {
      if (main_wins[i] == last_active_document_window) {
        active_win = last_active_document_window;
        break;
      }
    }
  }

  // Prune last_active_document_window if closed
  int last_doc_alive = 0;
  for (int i = 0; i < main_count; i++) {
    if (main_wins[i] == last_active_document_window) {
      last_doc_alive = 1;
      break;
    }
  }
  if (!last_doc_alive) {
    last_active_document_window = (main_count > 0) ? main_wins[0] : None;
  }

  Window stack_wins[64];
  int stack_count = query_stacking_list(dpy, root, stack_wins, 64);

  uint8_t win_payload[V2_MAX_PAYLOAD];
  size_t off = 0;
  if (off + 18 + (size_t)stack_count * 8 + 2 <= V2_MAX_PAYLOAD) {
    put_u64_be(win_payload + off, (uint64_t)active_win);
    off += 8;
    put_u64_be(win_payload + off, (uint64_t)last_active_document_window);
    off += 8;
    put_u16_be(win_payload + off, (uint16_t)stack_count);
    off += 2;
    for (int i = 0; i < stack_count; i++) {
      put_u64_be(win_payload + off, (uint64_t)stack_wins[i]);
      off += 8;
    }
    size_t win_count_off = off;
    off += 2;
    uint16_t emitted_wins = 0;
    for (int i = 0; i < main_count; i++) {
      char *title = get_window_title(dpy, main_wins[i]);
      const char *clean_title = title ? title : "Untitled";
      size_t tlen = strlen(clean_title);
      if (tlen > 1024)
        tlen = 1024;
      if (off + 11 + tlen > V2_MAX_PAYLOAD) {
        if (title)
          free(title);
        break;
      }
      uint8_t wflags = 0;
      if (is_maximized_state(dpy, main_wins[i]))
        wflags |= V2_WIN_FLAG_MAXIMIZED;
      if (is_decorated_state(dpy, main_wins[i]))
        wflags |= V2_WIN_FLAG_DECORATED;
      if (main_wins[i] == active_win)
        wflags |= V2_WIN_FLAG_IS_ACTIVE;

      put_u64_be(win_payload + off, (uint64_t)main_wins[i]);
      off += 8;
      win_payload[off++] = wflags;
      put_u16_be(win_payload + off, (uint16_t)tlen);
      off += 2;
      if (tlen > 0) {
        memcpy(win_payload + off, clean_title, tlen);
        off += tlen;
      }
      emitted_wins++;
      if (title)
        free(title);
    }
    put_u16_be(win_payload + win_count_off, emitted_wins);

    if (!has_last_v2_windows || (uint32_t)off != last_v2_windows_len ||
        memcmp(win_payload, last_v2_windows_payload, off) != 0) {
      memcpy(last_v2_windows_payload, win_payload, off);
      last_v2_windows_len = (uint32_t)off;
      has_last_v2_windows = 1;
      emit_v2_frame(V2_MSG_WINDOWS_SNAPSHOT, 0, win_payload, (uint32_t)off);
    }
  }

  // Emit DIALOG_STATE
  char prompt_buf[1024] = "";
  Window top_transient = None;
  if (dialog_count > 0) {
    Window target_dialog = None;
    for (int i = 0; i < dialog_count; i++) {
      if (dialog_wins[i] == active_win) {
        target_dialog = active_win;
        break;
      }
    }
    if (target_dialog == None) {
      target_dialog = dialog_wins[dialog_count - 1];
    }
    XGetTransientForHint(dpy, target_dialog, &top_transient);
    char *d_title = get_window_title(dpy, target_dialog);
    if (d_title) {
      char *nl = strchr(d_title, '\n');
      if (nl)
        *nl = '\0';
      nl = strchr(d_title, '\r');
      if (nl)
        *nl = '\0';
      char *start = d_title;
      while (isspace((unsigned char)*start))
        start++;
      char *end = start + strlen(start);
      while (end > start && isspace((unsigned char)*(end - 1)))
        end--;
      *end = '\0';
      char *suffix = case_str_search(start, "- xournal++");
      if (suffix) {
        while (suffix > start && isspace((unsigned char)*(suffix - 1)))
          suffix--;
        *suffix = '\0';
      }
      snprintf(prompt_buf, sizeof(prompt_buf), "%s", start);
      free(d_title);
    }
  }
  size_t plen = strlen(prompt_buf);
  uint8_t d_payload[V2_MAX_PAYLOAD];
  if (12 + plen <= V2_MAX_PAYLOAD) {
    put_u16_be(d_payload, (uint16_t)dialog_count);
    put_u64_be(d_payload + 2, (uint64_t)top_transient);
    put_u16_be(d_payload + 10, (uint16_t)plen);
    if (plen > 0) {
      memcpy(d_payload + 12, prompt_buf, plen);
    }
    uint32_t dlen = (uint32_t)(12 + plen);
    if (!has_last_v2_dialog || dlen != last_v2_dialog_len ||
        memcmp(d_payload, last_v2_dialog_payload, dlen) != 0) {
      memcpy(last_v2_dialog_payload, d_payload, dlen);
      last_v2_dialog_len = dlen;
      has_last_v2_dialog = 1;
      emit_v2_frame(V2_MSG_DIALOG_STATE, 0, d_payload, dlen);
    }
  }
}

static void handle_v2_command(Display *dpy, Window root, uint8_t msg_type,
                              const uint8_t *payload, uint32_t payload_len) {
  switch (msg_type) {
  case V2_CMD_SNAP_BATCH: {
    if (payload_len < 11)
      return;
    uint8_t flags = payload[0];
    int do_raise = (flags & V2_BATCH_FLAG_RAISE) != 0;
    int do_unmax = (flags & V2_BATCH_FLAG_UNMAXIMIZE) != 0;
    Window focus_wid = (Window)get_u64_be(payload + 1);
    uint16_t count = get_u16_be(payload + 9);
    if (count > 32 || 11 + (uint32_t)count * 24 > payload_len)
      return;

    Window batch_wins[32];
    int xs[32], ys[32], ws[32], hs[32];
    int valid_count = 0;
    size_t off = 11;
    for (uint16_t i = 0; i < count; i++) {
      Window wid = (Window)get_u64_be(payload + off);
      off += 8;
      int x = get_i32_be(payload + off);
      off += 4;
      int y = get_i32_be(payload + off);
      off += 4;
      int w = get_i32_be(payload + off);
      off += 4;
      int h = get_i32_be(payload + off);
      off += 4;
      if (wid != None) {
        batch_wins[valid_count] = wid;
        xs[valid_count] = x;
        ys[valid_count] = y;
        ws[valid_count] = (w > 0) ? w : 1;
        hs[valid_count] = (h > 0) ? h : 1;
        valid_count++;
      }
    }

    if (do_unmax && valid_count > 0) {
      Window max_wins[32];
      int max_count = 0;
      for (int i = 0; i < valid_count; i++) {
        if (is_maximized_state(dpy, batch_wins[i])) {
          set_window_maximized_state(dpy, root, batch_wins[i], 0);
          max_wins[max_count++] = batch_wins[i];
        }
      }
      if (max_count > 0) {
        wait_unmaximize_settled(dpy, max_wins, max_count, 80);
      }
    }

    for (int i = 0; i < valid_count; i++) {
      XMoveResizeWindow(dpy, batch_wins[i], xs[i], ys[i], ws[i], hs[i]);
    }
    if (do_raise) {
      for (int i = valid_count - 1; i >= 0; i--) {
        XRaiseWindow(dpy, batch_wins[i]);
      }
    }
    if (focus_wid != None) {
      activate_window_wm(dpy, root, focus_wid, 1);
    }
    XSync(dpy, False);
    break;
  }
  case V2_CMD_APPLY_WINDOW_STATE: {
    if (payload_len < 10)
      return;
    Window wid = (Window)get_u64_be(payload);
    uint8_t decor = payload[8];
    uint8_t mode = payload[9];
    if (wid == None)
      return;
    set_window_decorations(dpy, root, wid, decor != 0 ? 1 : 0);
    if (mode == V2_STATE_MODE_MAXIMIZED) {
      set_window_maximized_state(dpy, root, wid, 1);
    } else if (mode == V2_STATE_MODE_FREE) {
      if (is_maximized_state(dpy, wid)) {
        set_window_maximized_state(dpy, root, wid, 0);
        wait_unmaximize_settled(dpy, &wid, 1, 80);
      }
    } else if (mode == V2_STATE_MODE_RECT && payload_len >= 26) {
      int x = get_i32_be(payload + 10);
      int y = get_i32_be(payload + 14);
      int w = get_i32_be(payload + 18);
      int h = get_i32_be(payload + 22);
      snap_window_geometry_opts(dpy, root, wid, x, y, w, h, 1, 0);
    }
    XSync(dpy, False);
    break;
  }
  case V2_CMD_ACTIVATE: {
    if (payload_len < 9)
      return;
    Window wid = (Window)get_u64_be(payload);
    int respect_dialogs = (payload[8] & V2_ACTIVATE_FLAG_RESPECT_DIALOGS) != 0;
    if (wid != None) {
      activate_window_wm(dpy, root, wid, respect_dialogs);
    }
    break;
  }
  case V2_CMD_CLOSE: {
    if (payload_len < 8)
      return;
    Window wid = (Window)get_u64_be(payload);
    if (wid != None) {
      close_window_graceful(dpy, wid);
      XFlush(dpy);
    }
    break;
  }
  default:
    break;
  }
}

static uint8_t v2_rx_buf[V2_HEADER_SIZE + V2_MAX_PAYLOAD];
static size_t v2_rx_len = 0;

static void process_v2_stdin_buffer(Display *dpy, Window root) {
  while (v2_rx_len >= V2_HEADER_SIZE) {
    if (v2_rx_buf[0] != V2_MAGIC || v2_rx_buf[1] != V2_VERSION) {
      // Resynchronize to next magic byte on stream corruption
      memmove(v2_rx_buf, v2_rx_buf + 1, v2_rx_len - 1);
      v2_rx_len--;
      continue;
    }
    uint8_t msg_type = v2_rx_buf[2];
    uint32_t payload_len = get_u32_be(v2_rx_buf + 4);
    if (payload_len > V2_MAX_PAYLOAD) {
      // Drop corrupt header
      memmove(v2_rx_buf, v2_rx_buf + V2_HEADER_SIZE, v2_rx_len - V2_HEADER_SIZE);
      v2_rx_len -= V2_HEADER_SIZE;
      continue;
    }
    size_t frame_len = V2_HEADER_SIZE + (size_t)payload_len;
    if (v2_rx_len < frame_len) {
      break;
    }
    handle_v2_command(dpy, root, msg_type, v2_rx_buf + V2_HEADER_SIZE,
                      payload_len);
    memmove(v2_rx_buf, v2_rx_buf + frame_len, v2_rx_len - frame_len);
    v2_rx_len -= frame_len;
  }
}

static void handle_ipc_command(Display *dpy, Window root, const char *line);

static char ipc_accum[8192];
static size_t ipc_accum_len = 0;

static void process_ipc_stream(Display *dpy, Window root) {
  while (1) {
    char *nl = (char *)memchr(ipc_accum, '\n', ipc_accum_len);
    if (!nl) {
      break;
    }
    *nl = '\0';
    if (nl > ipc_accum && *(nl - 1) == '\r') {
      *(nl - 1) = '\0';
    }
    handle_ipc_command(dpy, root, ipc_accum);
    size_t line_len = (size_t)((nl - ipc_accum) + 1);
    memmove(ipc_accum, ipc_accum + line_len, ipc_accum_len - line_len);
    ipc_accum_len -= line_len;
  }
}

static void handle_ipc_command(Display *dpy, Window root, const char *line) {
  if (!line || !*line)
    return;
  while (*line == ' ' || *line == '\t')
    line++;
  if (*line == '\0' || *line == '\n')
    return;

  if (strncmp(line, "SNAP_BATCH ", 11) == 0) {
    process_snap_batch(dpy, root, line + 11);
  } else if (strncmp(line, "SNAP ", 5) == 0) {
    unsigned long wid = 0;
    int x = 0, y = 0, w = 0, h = 0;
    if (sscanf(line + 5, "%lu %d %d %d %d", &wid, &x, &y, &w, &h) == 5) {
      snap_window_geometry(dpy, root, (Window)wid, x, y, w, h);
      XFlush(dpy);
    }
  } else if (strncmp(line, "UNMAXIMIZE ", 11) == 0) {
    unsigned long wid = strtoul(line + 11, NULL, 0);
    if (wid != 0) {
      set_window_maximized_state(dpy, root, (Window)wid, 0);
      XFlush(dpy);
    }
  } else if (strncmp(line, "MAXIMIZE ", 9) == 0) {
    unsigned long wid = strtoul(line + 9, NULL, 0);
    if (wid != 0) {
      set_window_maximized_state(dpy, root, (Window)wid, 1);
      XFlush(dpy);
    }
  } else if (strncmp(line, "SET_DECOR ", 10) == 0) {
    unsigned long wid = 0;
    int decor = 0;
    if (sscanf(line + 10, "%lu %d", &wid, &decor) == 2) {
      set_window_decorations(dpy, root, (Window)wid, decor);
      XFlush(dpy);
    }
  } else if (strncmp(line, "ACTIVATE ", 9) == 0) {
    unsigned long wid = strtoul(line + 9, NULL, 0);
    if (wid != 0) {
      activate_window(dpy, root, (Window)wid);
      XFlush(dpy);
    }
  } else if (strncmp(line, "CLOSE ", 6) == 0) {
    unsigned long wid = strtoul(line + 6, NULL, 0);
    if (wid != 0) {
      close_window_graceful(dpy, (Window)wid);
      XFlush(dpy);
    }
  }
}

int main(int argc, char **argv) {
  // Install custom error handler so closing dialogs never abort this process
  XSetErrorHandler(ignore_x_errors);

  Display *dpy = NULL;

  // Retry connection while X server boots up (faster 50ms interval)
  int max_retries = (argc > 1) ? 10 : 50;
  for (int i = 0; i < max_retries; i++) {
    dpy = XOpenDisplay(NULL);
    if (dpy)
      break;
    usleep(50000); // 50ms
  }

  if (!dpy) {
    fprintf(stderr, "xopp-title-watcher: Failed to connect to X display\n");
    return 1;
  }

  init_atoms(dpy);
  Window root = DefaultRootWindow(dpy);

  int use_protocol_v2 = 0;
  if (argc > 1) {
    if (strcmp(argv[1], "--protocol=v2") == 0) {
      use_protocol_v2 = 1;
    } else if (strcmp(argv[1], "--close-window") == 0 && argc > 2) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      close_window_graceful(dpy, target);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--snap-window") == 0 && argc > 6) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      int x = atoi(argv[3]);
      int y = atoi(argv[4]);
      int w = atoi(argv[5]);
      int h = atoi(argv[6]);
      snap_window_geometry(dpy, root, target, x, y, w, h);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--snap-batch") == 0 && argc > 2) {
      process_snap_batch(dpy, root, argv[2]);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--unmaximize") == 0 && argc > 2) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      set_window_maximized_state(dpy, root, target, 0);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--maximize") == 0 && argc > 2) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      set_window_maximized_state(dpy, root, target, 1);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--set-decor") == 0 && argc > 3) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      int decor = atoi(argv[3]);
      set_window_decorations(dpy, root, target, decor);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--activate-window") == 0 && argc > 2) {
      Window target = (Window)strtoul(argv[2], NULL, 0);
      activate_window(dpy, root, target);
      XFlush(dpy);
      printf("OK\n");
      XCloseDisplay(dpy);
      return 0;
    } else if (strcmp(argv[1], "--list-dialogs") == 0 ||
               strcmp(argv[1], "--check-dialogs") == 0) {
      Window main_wins[64];
      Window dialog_wins[64];
      int main_count = 0, dialog_count = 0;
      query_managed_xournal_windows(dpy, root, main_wins, &main_count,
                                    dialog_wins, &dialog_count, 64);
      for (int i = 0; i < dialog_count; i++) {
        printf("%lu\n", (unsigned long)dialog_wins[i]);
      }
      fflush(stdout);
      XCloseDisplay(dpy);
      return (dialog_count > 0) ? 0 : 1;
    } else if (strcmp(argv[1], "--list-windows") == 0) {
      Window main_wins[64];
      Window dialog_wins[64];
      int main_count = 0, dialog_count = 0;
      query_managed_xournal_windows(dpy, root, main_wins, &main_count,
                                    dialog_wins, &dialog_count, 64);
      for (int i = 0; i < main_count; i++) {
        printf("%lu\n", (unsigned long)main_wins[i]);
      }
      for (int i = 0; i < dialog_count; i++) {
        printf("%lu\n", (unsigned long)dialog_wins[i]);
      }
      fflush(stdout);
      XCloseDisplay(dpy);
      return 0;
    }
  }

  XSelectInput(dpy, root, PropertyChangeMask | SubstructureNotifyMask);
  if (use_protocol_v2) {
    emit_v2_hello();
    evaluate_and_emit_status_v2(dpy, root);
  } else {
    evaluate_and_emit_status(dpy, root);
  }

  int stdin_flags = fcntl(STDIN_FILENO, F_GETFL, 0);
  if (stdin_flags >= 0) {
    fcntl(STDIN_FILENO, F_SETFL, stdin_flags | O_NONBLOCK);
  }

  int x11_fd = ConnectionNumber(dpy);
  XEvent ev;

  while (1) {
    int need_update = 0;
    while (XPending(dpy) > 0) {
      XNextEvent(dpy, &ev);
      if (ev.type == PropertyNotify) {
        if (ev.xproperty.atom == net_wm_name ||
            ev.xproperty.atom == XA_WM_NAME ||
            ev.xproperty.atom == net_wm_visible_name ||
            ev.xproperty.atom == net_active ||
            ev.xproperty.atom == net_client_list ||
            ev.xproperty.atom == net_client_list_stacking ||
            ev.xproperty.atom == net_wm_window_type ||
            ev.xproperty.atom == net_wm_state ||
            ev.xproperty.atom == motif_wm_hints) {
          need_update = 1;
        }
      } else if (ev.type == DestroyNotify) {
        prune_subscribed_window(ev.xdestroywindow.window);
        need_update = 1;
      } else if (ev.type == CreateNotify || ev.type == MapNotify ||
                 ev.type == ReparentNotify || ev.type == UnmapNotify) {
        need_update = 1;
      }
    }

    if (need_update) {
      if (use_protocol_v2) {
        evaluate_and_emit_status_v2(dpy, root);
      } else {
        evaluate_and_emit_status(dpy, root);
      }
    }

    struct pollfd pfds[2];
    pfds[0].fd = x11_fd;
    pfds[0].events = POLLIN;
    pfds[0].revents = 0;
    pfds[1].fd = STDIN_FILENO;
    pfds[1].events = POLLIN;
    pfds[1].revents = 0;

    int ret = poll(pfds, 2, 400); // 400ms periodic refresh & poll
    if (ret > 0) {
      int stdin_eof = 0;
      if (pfds[1].revents & (POLLIN | POLLHUP | POLLERR | POLLNVAL)) {
        if (use_protocol_v2) {
          while (1) {
            if (v2_rx_len >= sizeof(v2_rx_buf)) {
              process_v2_stdin_buffer(dpy, root);
              if (v2_rx_len >= sizeof(v2_rx_buf)) {
                v2_rx_len = 0;
              }
            }
            ssize_t n = read(STDIN_FILENO, v2_rx_buf + v2_rx_len,
                             sizeof(v2_rx_buf) - v2_rx_len);
            if (n > 0) {
              v2_rx_len += (size_t)n;
              process_v2_stdin_buffer(dpy, root);
            } else if (n < 0) {
              if (errno == EAGAIN || errno == EWOULDBLOCK) {
                break;
              }
              stdin_eof = 1;
              break;
            } else {
              stdin_eof = 1;
              break;
            }
          }
        } else {
        static int ipc_discarding_long_line = 0;
        while (1) {
          if (ipc_discarding_long_line) {
            char discard[512];
            ssize_t dn = read(STDIN_FILENO, discard, sizeof(discard));
            if (dn > 0) {
              char *nl = memchr(discard, '\n', (size_t)dn);
              if (nl) {
                ipc_discarding_long_line = 0;
                size_t rem = (size_t)dn - (size_t)(nl - discard + 1);
                if (rem > 0 && rem < sizeof(ipc_accum)) {
                  memcpy(ipc_accum, nl + 1, rem);
                  ipc_accum_len = rem;
                  ipc_accum[ipc_accum_len] = '\0';
                  process_ipc_stream(dpy, root);
                } else {
                  ipc_accum_len = 0;
                }
              }
              continue;
            } else if (dn < 0) {
              if (errno == EAGAIN || errno == EWOULDBLOCK) {
                break;
              }
              stdin_eof = 1;
              break;
            } else {
              stdin_eof = 1;
              break;
            }
          }
          if (ipc_accum_len >= sizeof(ipc_accum) - 1) {
            ipc_accum_len = 0;
            ipc_discarding_long_line = 1;
            continue;
          }
          ssize_t n = read(STDIN_FILENO, ipc_accum + ipc_accum_len,
                           sizeof(ipc_accum) - 1 - ipc_accum_len);
          if (n > 0) {
            ipc_accum_len += (size_t)n;
            ipc_accum[ipc_accum_len] = '\0';
            process_ipc_stream(dpy, root);
          } else if (n < 0) {
            if (errno == EAGAIN || errno == EWOULDBLOCK) {
              break;
            }
            stdin_eof = 1;
            break;
          } else {
            // EOF on stdin
            stdin_eof = 1;
            break;
          }
        }
        }
      }
      int pending_rx_empty = use_protocol_v2 ? (v2_rx_len == 0) : (ipc_accum_len == 0);
      if (stdin_eof || ((pfds[1].revents & POLLHUP) && pending_rx_empty)) {
        break;
      }
    } else if (ret == 0) {
      // Periodic sync check to guarantee title and dialog state are always
      // current
      if (use_protocol_v2) {
        evaluate_and_emit_status_v2(dpy, root);
      } else {
        evaluate_and_emit_status(dpy, root);
      }
    }
  }

  XCloseDisplay(dpy);
  return 0;
}
