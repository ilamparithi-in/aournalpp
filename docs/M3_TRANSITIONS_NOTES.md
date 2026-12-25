# Material 3 Motion & Transitions Reference Notes

Verified directly in the built-in browser (HTTP 200, no redirects):
* [Applying easing & duration](https://m3.material.io/styles/motion/easing-and-duration/applying-easing-duration)
* [Transition patterns](https://m3.material.io/styles/motion/transitions/transition-patterns)
* [Applying transitions](https://m3.material.io/styles/motion/transitions/applying-transitions)

Also referenced for exact token definitions:
* [Easing & duration: Tokens & specs](https://m3.material.io/styles/motion/easing-and-duration/tokens-specs)
* [Motion physics overview & specs](https://m3.material.io/styles/motion/overview/specs)

> Ground-truth M3 reference independent of existing Aournal++ ADRs. ADR conflicts are flagged separately in the implementation plan.

---

## 1. Two M3 Motion Systems (Status Verbatim from M3 Docs)

* From *Applying easing & duration*: *"In the expressive update, components and motion now use the motion physics system, which uses springs. Products should migrate to the new system. **The easing and duration system is still used for transitions** and can be used by teams that haven't yet updated to M3 Expressive, **but is no longer maintained.**"*
* From *Transition patterns* & *Applying transitions*: *"M3 transitions use the legacy easing and duration system. They'll eventually be updated to use the motion physics system."*

### A. Easing & Duration System (Currently Used by Transitions)

**Suggested default pairs:**

| Easing | Duration | Transition Type |
| :--- | :--- | :--- |
| Emphasized | `500ms` | Begin and end on screen |
| Emphasized decelerate | `400ms` | Enter the screen |
| Emphasized accelerate | `200ms` | Exit the screen *(permanently)* |
| Standard | `300ms` | Begin and end on screen *(small utility / fallback)* |
| Standard decelerate | `250ms` | Enter the screen *(small utility)* |
| Standard accelerate | `200ms` | Exit the screen *(small utility)* |

**Easing rules:**
* M3 vs M2: M3 easing has **snappy takeoffs and very soft landings**, with slightly longer durations than M2 to come to a gentle rest.
* **Emphasized easing set** is recommended for most transitions (captures M3's style).
  * Default Android `PathInterpolator`: `M 0,0 C 0.05, 0, 0.133333, 0.06, 0.166666, 0.4 C 0.208333, 0.82, 0.25, 1, 1, 1`
  * Decelerate: `cubic-bezier(0.05, 0.7, 0.1, 1.0)`
  * Accelerate: `cubic-bezier(0.3, 0.0, 0.8, 0.15)`
* **Standard easing set** is for small, quick utility-focused transitions (and fallback for platforms without emphasized easing, like web/iOS).
  * Default: `cubic-bezier(0.2, 0.0, 0.0, 1.0)`
  * Decelerate: `cubic-bezier(0.0, 0.0, 0.0, 1.0)`
  * Accelerate: `cubic-bezier(0.3, 0.0, 1.0, 1.0)`
* **Exit permanently vs. Exit temporarily (critical distinction!):**
  * **Exit permanently:** uses **Emphasized accelerate** (`200ms`) — ends at peak velocity, implying the component *cannot* be retrieved (e.g., dismissed bottom sheet / deleted item).
  * **Exit temporarily:** uses **Emphasized** (ends at rest just off screen) — implies the component *can* be retrieved (e.g., collapsible drawer / side sheet).

**Duration rules:**
* Scale duration with **transition area**: small areas get short durations (e.g., `200ms` radio buttons), large areas get long durations (e.g., `500ms` album expanding full-screen).
* **Enter vs. exit:** exits/dismissals/collapses are shorter (`200ms`) because they require less attention than the next task; enters/persistent transitions are longer (`400ms`–`500ms`) to guide focus.
* **Do:** Well-tuned duration that is quick and easy to follow.
* **Don't:** So short it becomes jarring/abrupt, or so long users feel like they're waiting.
* **Duration tiers (`tokens-specs`):** `short1–4` (`50/100/150/200ms`), `medium1–4` (`250/300/350/400ms`), `long1–4` (`450/500/550/600ms`), `extra-long1–4` (`700–1000ms`).

### B. Motion Physics System (Components, Interactions, Gestures)

Used for interactive components and state changes (`MaterialTheme.motionScheme` in Compose):
* **Expressive:** fast spatial `0.6 / 800`, default spatial `0.8 / 380`, slow spatial `0.8 / 200`; effects `1.0 / 3800`, `1.0 / 1600`, `1.0 / 800`.
* **Standard:** fast spatial `0.9 / 1400`, default spatial `0.9 / 700`, slow spatial `0.9 / 300`; effects `1.0 / 3800`, `1.0 / 1600`, `1.0 / 800`.

---

## 2. What Makes a Good Transition? (All 8 Verbatim Rules)

1. **Follows accessibility settings:** When reduced motion is ON:
   * Use **subtle fades** instead of intense sliding or scaling animations.
   * Disable decorative effects like parallax or shape morphing.
2. **Consistent:** Use the same transition type for the same navigation pattern across the app so it feels cohesive and predictable.
3. **Stable layouts:** Use **skeleton loaders** with subtle pulsing animations. **Don't** let content shift positions or pop in abruptly.
4. **No jarring jump cuts:** Avoid jump cuts as the default (disorienting). *Exception:* when pure efficiency is a top priority (e.g., opening a menu in a productivity app), a jump cut may be preferred.
5. **Coherent spatial model:** Match gesture/layout axis (e.g., horizontal carousel collapses horizontally, never switches to vertical).
6. **Unified direction:** Move grouped elements along a single primary axis. **Don't** animate many persistent sub-elements independently in crisscrossing directions.
7. **Clean fades:**
   * **Fully fade out** old content *before* fading new content in to avoid overlapping semi-transparent messy frames.
   * If a cross-fade is necessary, keep it quick and hide it during the fastest part of the transition.
   * **Don't** slowly fade components on top of other content as they enter/exit.
   * **Don't fade a bottom sheet** as it enters or exits — it creates distracting cross-faded frames.
   * For a dialog entering in the middle of the screen, use a **short fade** duration to hide that part of the transition.
8. **Simple style:** Transitions are frequent and cover large screen areas. **Don't** use overt style effects like **bouncy springs** on common transitions.

---

## 3. The 6 Transition Patterns (Exact Do / Don't / Caution)

| Pattern | When to Use | Exact M3 Behavior | Do / Caution / Don't |
| :--- | :--- | :--- | :--- |
| **Container transform** | Expanding an element to show more detail (cards, lists, image galleries, search boxes, sheets, FABs, chips). | Persistent container or hero image seamlessly connects start and end bounds. Strongest, most expressive pattern. | **Do:** Hero moments & shallow hierarchies (e.g., thumbnail → fullscreen).<br>**Don't:** Deep utility-focused hierarchies (e.g., Settings → Battery life — excessive motion).<br>**Don't:** Use forward/backward on hero moments (use container transform instead). |
| **Forward and backward** | Consecutive levels of hierarchy (lists, cards, buttons, links — e.g., inbox → message thread, setup wizard). | **Android default:** horizontal slide **with fade** (reduces motion so screens don't slide the full width). *(iOS uses parallax instead.)* MDC `MaterialSharedAxis.X` uses `30dp` slide + fade. | **Do:** Use platform defaults for common hierarchical navigation.<br>**Caution:** Container transform is custom and can feel excessive for high-frequency navigation. |
| **Lateral** | Peer content in the same set (tabs, carousels, photo galleries). | Grouped elements slide horizontally in unison — **NO fade and NO parallax!** Hints at swipe gesture. | **Do:** Tabs, carousels, galleries slide cleanly with no fade.<br>**Caution:** Fading content while sliding makes the peer/swipe relationship less obvious and gets confused with forward/backward.<br>**Don't:** Use for hierarchical navigation (excessive, implies equal peers).<br>**Don't:** Use for top-level destinations (conflicts with carousels/swipeable list items). |
| **Top level** | Unrelated top-level destinations (navigation bar, rail, drawer). | **Quick fade:** exiting screen fades out completely, then entering screen fades in. No grouping, no persistent elements, no slide. | **Do:** Use quick fade on nav bar, rail, drawer.<br>**Don't:** Use lateral sliding between top-level destinations (conflicts with carousel/swipe gestures). |
| **Enter and exit** | Components entering/exiting in context:<br>• *Within bounds:* FABs, dialogs, menus, snackbars, time pickers, tooltips.<br>• *Beyond bounds:* app bars, banners, nav bar/rail/drawer, sheets. | • *Within bounds (Android):* expand/collapse along **X or Y axis** away from the anchor edge (top menu expands down, bottom snackbar expands up). **Avoid scale and z-axis motion** (conflicts with M3's reduced tonal elevation model).<br>• *Beyond bounds (Android):* slide on/off screen while expanding/collapsing along X or Y axis (coplanar side sheets shrink main content area). | **Spatial model:** Notifications from **top**; nav drawer from **left**; bottom sheets & keyboard from **bottom**.<br>**Don't:** Fade bottom sheets as they enter/exit.<br>**Don't:** Use enter/exit (full-height slide) for hierarchical screens. |
| **Skeleton loaders** | Temporary loading state → fully loaded UI. | UI abstraction hinting at where content will appear. Subtle pulsing animation moving **top-left → bottom-right**. Content **quickly fades in on top** once loaded. | **Do:** Stabilize layouts & reduce perceived latency.<br>**Don't:** Show blank loaders or let content pop in/shift (or flash "No files" while loading). |
