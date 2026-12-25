# Material 3 Transitions Reference Notes (Future Rewrite)

Source: [Material Design 3 — Applying transitions](https://m3.material.io/styles/motion/transitions/applying-transitions)

> Captured as a reference checklist for a near-future rewrite of Aournal++'s Compose transitions. No code changes have been made yet.

---

## 1. Core Principles

* **Simple & purposeful:** Transitions happen frequently and cover large portions of the screen. Keep them simple and functional—they exist to help users navigate and understand tasks, not to showcase heavily stylized motion.
* **Consistent:** Apply the same pattern to the same type of navigation everywhere so the app feels cohesive and predictable.
* **Unified direction:** Move grouped elements along a single primary axis instead of letting elements scatter or crisscross independently.
* **Stable layouts:** Prevent jarring layout shifts and content pop-in by using skeleton loaders with subtle pulsing animations during loading states.
* **Motion physics vs. legacy easing/duration:** Prefer M3 Expressive spring tokens (damping + stiffness) for modern organic motion, keeping alpha/opacity effects non-oscillating (critical damping `1.0f`) rather than underdamped springs. (Legacy M3 transitions paired easing curves—*Standard*, *Emphasized*, *Accelerate*, *Decelerate*—with shorter exit / longer enter durations.)

---

## 2. Choosing a Transition Pattern

| Pattern | When to Use | Do | Don't |
| :--- | :--- | :--- | :--- |
| **Container transform** | Morphing one element into another with a strong physical/visual link (card/thumbnail → detail view, FAB → sheet/menu). | Reserve for shallow hierarchies and key "hero" moments using a persistent container or focal image. | Don't use in deep, utility-focused hierarchies where the motion becomes excessive. |
| **Forward and backward** | Stepping sequentially or hierarchically between parent/child screens (e.g., list → detail, folder drill-down, wizard steps). | Slide along a shared axis with platform-appropriate fade and minimized travel distance; reverse direction when going back. | Don't mix unrelated directions or full-screen-height slides for hierarchy. |
| **Lateral** | Moving between peer/sibling views at the same level (e.g., sibling tabs or carousel pages). | Use horizontal peer-to-peer movement to communicate equivalent level. | Don't use for hierarchical push/pop or unrelated top-level destinations. |
| **Top level** | Switching unrelated top-level destinations via a navigation bar, navigation rail, or drawer. | Use a **quick fade** (fade out exiting screen, then fade in incoming screen) with no persistent elements or grouping. | Don't force a spatial slide connection between unrelated top-level sections. |
| **Enter and exit** | Introducing or dismissing a component within or across screen bounds (dialogs, bottom sheets, floating menus/bars). | Animate in context over the current screen; keep dialog fades short to obscure the mid-transition frame. | Don't slide full-screen height for hierarchical navigation. |
| **Skeleton loaders** | Transitioning from an indeterminate loading state to loaded content. | Use subtle pulsing placeholders (top-left → bottom-right) that hint at final layout; quickly fade real content in on top once ready. | Don't let content shift or abruptly pop in. |

---

## 3. Clean Fades & Persistent Elements

* **Clean fades:** Fully fade out outgoing content *before* fading incoming content in so semi-transparent layers never overlap into muddy frames.
* **Fast cross-fades:** When a cross-fade is unavoidable, keep it brief and hide it during the fastest part of the transition.
* **No slow fade-overs:** Don't slowly fade entering/exiting components on top of other content.
* **Persistent elements:** Keep only the key anchor (container or hero image) persistent during a transform to guide attention without visual clutter.

---

## 4. Accessibility (Reduced Motion)

When the user enables reduced motion / remove animations:
* Replace intense sliding, scaling, parallax, or spatial movement with **subtle fades**.
* **Disable decorative effects** such as parallax scrolling, spring bounces, and shape-morphing animations.

---

## 5. Current Aournal++ Audit (Areas to Revisit in Rewrite)

Based on the current implementation in `app/src/main/java/dev/ilamparithi/aournalpp/ui/`:

| Location | Current Behavior | M3 Rewrite Recommendation |
| :--- | :--- | :--- |
| `ui/shell/MainAppShell.kt` (`tabTransitionSpec`) | Uses horizontal `SpringSlideTransition` between `NavigationRail` / bottom-bar tabs (`WORKSPACE`, `HOME`, `FILES`, `CLOUD`, `SETTINGS`, `ABOUT`). | Switch to **Top level** pattern: quick fade-out → fade-in with no directional slide. |
| `ui/animation/SpringSlideTransition.kt` | Runs overlapping `slideInHorizontally + fadeIn` together with `slideOutHorizontally + fadeOut`, using `FADE_DAMPING = 0.9f` (slightly underdamped) and `SLIDE_DAMPING = 0.82f`. | Use non-oscillating damping (`1.0f`, e.g., `FAST_EFFECTS_DAMPING` / `DEFAULT_EFFECTS_DAMPING` from `AppAnimationSpecs.kt`) for alpha. Stagger or sequence exit fade-out before enter fade-in (or hide quick cross-fade during fastest motion). Provide distinct helpers for **Top level**, **Forward/backward**, and **Lateral**. |
| `ui/cloud/CloudScreen.kt` (`CloudSubpageTransition`, `ServiceDetailTransition`) | Uses raw full-width slides (`width -> -width`) and `fadeIn(tween(150)) togetherWith fadeOut(tween(150))`, bypassing shared transition helpers and reduced-motion checks directly in the spec. | Migrate to shared **Forward and backward** / **Top level** specs that honor `LocalMotionPreferences.current.reduceAnimations` and avoid full-width travel. |
| `ui/settings/SettingsNavigationHost.kt` (`SettingsDetailTransition`, `CompactSettingsTransition`, `FullPageSettingsTransition`) | All three use `SpringSlideTransition` with directional slides. | Keep **Forward and backward** for compact push/pop and full-page subpages. Revisit wide-screen detail pane (`SettingsDetailTransition`)—switching between unrelated sidebar categories fits **Top level** quick fade better than directional sliding. |
| `ui/DocumentHubScreen.kt` (`folderNavigationTransition`) | Uses `SpringSlideTransition.folderNavigationTransitionSpec` on `Pair(currentDirCanonicalPath, isViewingTrash)`. | Keep **Forward and backward** for folder drill-down/up; consider a **Top level** fade when toggling `isViewingTrash` rather than treating it as folder depth. |
| `ui/animation/AppAnimationSpecs.kt` & `ui/animation/ReduceMotionProvider.kt` | Already defines M3 Expressive spring tokens (`FAST_SPATIAL`, `DEFAULT_SPATIAL`, `FAST_EFFECTS`, `DEFAULT_EFFECTS`) and exposes `LocalMotionPreferences.current.reduceAnimations`. | Reuse these tokens everywhere instead of duplicating spring constants. Audit `enterFade()`/`exitFade()`/`springFloat()` when `reduceAnimations == true` (currently `EnterTransition.None`/`snap()` in some places, `tween(120/100)` in `SpringSlideTransition`) for consistent subtle-fade behavior and disabling decorative bounces/infinite motion. |
| Future candidates | Not currently standardized. | Consider **Container transform** strictly for shallow hero moments (e.g., note preview/card expansion, not deep hierarchies) and **Skeleton loaders** for Document Hub / Cloud loading states to reduce perceived latency and layout shift. |
