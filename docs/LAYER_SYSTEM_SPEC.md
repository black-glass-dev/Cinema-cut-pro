# How the Layer System Will Work in Our App (KineMaster + Node Video combined)

**For:** the implementing agent
**Date:** 2026-12-04
**Research backup:** `docs/layer-system-research.md`

We are adding **two layer behaviors** into our video editing app:

- **A. KineMaster style** — one fixed **Main Layer** plus optional **Layers**, chosen at import time via one Import button: **"Import as Main Layer"** / **"Import as Layer"**.
- **B. Node Video style** — every file imported "as Layer" becomes **its own new layer row, appended one below another** in the timeline, and the newest layer renders **on top** (picture-in-picture).

---

## 1. Core concepts (vocabulary the agent must use)

| Term | Meaning in our app |
|------|--------------------|
| **Project** | One video being edited. Has canvas size, FPS, and exactly **one Main Layer** + a list of **Layers**. |
| **Main Layer** | The top row of the timeline. Holds the main clips in a strict sequence. Sets the **project duration**. KineMaster "Primary Timeline". |
| **Layer** | Any row below the Main Layer. Each layer holds one clip/item with an absolute start time. KineMaster "Secondary Timeline" + Node Video "one layer per clip". |
| **Clip** | A piece of media (video/image/audio) with `srcIn`/`srcOut` (trim inside the source file) and `start`/`duration` on the timeline. |
| **Playhead** | The vertical cursor line. Imports and most edits happen at the playhead. |
| **Z-order** | Render order (which layer is in front). Independent from the row position in the timeline UI. |

---

## 2. The Import button and its dialog (KineMaster copy)

There is **one Import button** in the editor toolbar. Flow:

1. User taps **Import** → system file picker opens → user selects one or more files (video / image / audio).
2. A dialog appears with exactly **two options**:
   - **Import as Main Layer**
   - **Import as Layer**
3. Behavior depends on the choice (sections 4 and 5).

**Guard rule (from KineMaster):** if the Main Layer is empty, **"Import as Layer" is disabled** with a hint: *"Add at least one clip as Main Layer first."*

### Chart 1 — Import flow (flowchart)

```mermaid
flowchart TD
    A([User taps Import button]) --> B[File picker opens]
    B --> C[User selects 1..n files]
    C --> D{Dialog: Import as?}
    D -->|Import as Main Layer| E[Append each file to MAIN LAYER<br/>in selection order, no gaps]
    D -->|Import as Layer| F[Each file becomes a NEW Layer row<br/>appended below the previous rows]
    E --> G[Playhead jumps to end of last added clip]
    F --> H[Each new layer starts at playhead position<br/>images get default layer duration]
    G --> I[Timeline + preview refresh]
    H --> I
    D -. disabled if Main Layer empty .-> J["Import as Layer" greyed out]
```

### Chart 2 — The dialog UI (mock)

```
┌─────────────────────────────┐
│  Select files...            │
│  ☑ clip1.mp4                │
│  ☑ clip2.mp4                │
│  ☑ photo.jpg                │
│                             │
│  ┌───────────────────────┐  │
│  │  Import as Main Layer │  │  ← goes to top row, sequential
│  ├───────────────────────┤  │
│  │  Import as Layer      │  │  ← each file = new row below
│  └───────────────────────┘  │     (disabled if main layer empty)
└─────────────────────────────┘
```

---

## 3. Data model

### Chart 3 — Class diagram

```mermaid
classDiagram
    class Project {
        +id: string
        +name: string
        +width, height, fps
        +mainLayer: MainLayer
        +layers: Layer[]
        +duration()  // = end of last Main Layer clip
    }
    class MainLayer {
        +clips: Clip[]   // strict sequence, no gaps, no overlaps
        +addClip(clip, insertBesidePlayhead)
        +removeClip(clip) // ripple: clips shift left
    }
    class Layer {
        +id: string
        +name: string        // original file name by default
        +type: video|image|text|overlay|audio|effect
        +clip: Clip          // absolute start + duration
        +zIndex: int         // render order, independent of row order
        +visible, locked: bool
        +opacity, blendMode
        +pinned: bool        // KineMaster Pin
        +keyframes: Keyframe[]
    }
    class Clip {
        +id: string
        +sourceUri: string
        +srcIn, srcOut: float   // trim inside source
        +start: float           // position on timeline (layers)
        +duration: float
        +transition: Transition // main layer only
    }
    Project "1" *-- "1" MainLayer
    Project "1" *-- "*" Layer
    MainLayer "1" *-- "*" Clip
    Layer "1" *-- "1" Clip
```

### Example project JSON (after the flows below)

```json
{
  "project": {
    "width": 1280, "height": 720, "fps": 30,
    "mainLayer": {
      "clips": [
        { "id": "c1", "sourceUri": "clip1.mp4", "srcIn": 0, "srcOut": 5, "duration": 5 },
        { "id": "c2", "sourceUri": "clip2.mp4", "srcIn": 0, "srcOut": 5, "duration": 5 }
      ]
    },
    "layers": [
      { "id": "L1", "name": "photo.jpg", "type": "image",
        "clip": { "sourceUri": "photo.jpg", "start": 0, "duration": 6 }, "zIndex": 1 },
      { "id": "L2", "name": "pip.mp4", "type": "video",
        "clip": { "sourceUri": "pip.mp4", "start": 2, "duration": 6 }, "zIndex": 2 },
      { "id": "L3", "name": "title", "type": "text",
        "clip": { "sourceUri": null, "start": 3, "duration": 4 }, "zIndex": 3 }
    ]
  }
}
```

> Note (matches the reverse-engineered KineMaster `.kine` format): the **main layer stores clips as an ordered list without start times** (position = sum of previous durations minus transition overlaps); **layers store absolute start/end times** and may extend past the main layer end (they just don't export).

---

## 4. Rule set A — Main Layer behavior (KineMaster Primary Timeline)

### Chart 4 — Sequence: "Import as Main Layer"

```mermaid
sequenceDiagram
    actor U as User
    participant UI as Import button
    participant D as Dialog
    participant ML as Main Layer
    participant TL as Timeline UI
    U->>UI: tap Import, select files
    UI->>D: show "Import as Main Layer / Import as Layer"
    U->>D: choose "Import as Main Layer"
    loop for each selected file, in order
        D->>ML: addClip(file) at side closest to playhead (or at end)
        ML->>ML: close gaps (no overlaps allowed)
    end
    ML->>TL: playhead jumps to END of last added clip
    TL->>U: refresh timeline + preview
```

### Chart 5 — Main Layer timeline rules

```
BEFORE import (playhead at 7s inside Clip B):
MAIN  [ Clip A 0-5 ][ Clip B 5-10 ][ Clip C 10-14 ]
                    ▲ playhead 7s

AFTER "Import as Main Layer" of new.mp4 (10s):
MAIN  [ Clip A 0-5 ][ Clip B 5-10 ][ NEW 10-20 ][ Clip C 20-24 ]
                                             ▲ playhead jumps to 20s
```

Main Layer rules (all KineMaster):

1. Clips are a **strict sequence**: no gaps, no overlaps (transitions are the only allowed overlap, handled by the engine).
2. New clip is inserted **beside the clip under the playhead, on the nearest side**; if playhead is on the last clip → appended at the end. Empty main layer → clip goes to time 0.
3. After import the **playhead jumps to the end of the newly added clip** (so the user can keep importing one after another).
4. **Project duration = end of the last main-layer clip.** Playback/export stops there; anything on layers beyond that point is ignored.
5. Minimum clip length **1 second** on the main layer.
6. **Transitions only between main-layer clips** (a "+" appears at each junction).
7. Delete/split on the main layer **ripples**: all clips to the right shift left to close the gap.
8. Trim only from the right edge (dragging it shifts everything right); move only to immediate left/right neighbor.
9. **Pan & Zoom, speed control** available only on main-layer clips.
10. Multiple files selected at once are appended **one after another in selection order** (this is how KineMaster imports a batch).

---

## 5. Rule set B — Layer behavior (KineMaster layers + Node Video stacking)

### Chart 6 — Sequence: "Import as Layer" (Node Video stacking)

```mermaid
sequenceDiagram
    actor U as User
    participant UI as Import button
    participant D as Dialog
    participant P as Project
    participant TL as Timeline UI
    U->>UI: tap Import, select files
    UI->>D: show dialog (Layer option enabled: main layer not empty)
    U->>D: choose "Import as Layer"
    loop for each selected file, in order
        D->>P: create NEW Layer { name = original file name, type from file }
        P->>P: layer.clip.start = current playhead; duration = clip length (image: default layer duration)
        P->>P: layer.zIndex = max(zIndex)+1  → newest renders ON TOP
        P->>TL: insert new ROW below the last layer row
    end
    TL->>U: rows stack one below another; preview shows PiP; playhead stays
```

### Chart 7 — Step-by-step: importing 3 files "as Layer" (timeline grows downward, Node Video style)

```
After import #1 (photo.jpg)          After import #2 (pip.mp4)         After import #3 (title text)
playhead at 0s                        playhead still at 0s              playhead still at 0s

TIME ─────────────────────────►      TIME ─────────────────────────►   TIME ─────────────────────────►
MAIN  [ A ][ B ][ C ]                MAIN  [ A ][ B ][ C ]             MAIN  [ A ][ B ][ C ]
L1    [ photo.jpg ]                   L2      [ pip.mp4 ]               L3        [ title ]
                                     L1    [ photo.jpg ]               L2      [ pip.mp4 ]
                                                                       L1    [ photo.jpg ]

render order (front → back):         render: L2 → L1 → MAIN           render: L3 → L2 → L1 → MAIN
L1 on top of MAIN (PiP)              newest (L2) renders on top
```

Layer rules (KineMaster + Node Video combined):

1. **Each imported file = one new Layer row, appended below the previous layer rows** (Node Video). Row order in the UI = creation order; it is **not** the render order.
2. **Newest layer renders on top** by default (`zIndex = max+1`) — Node Video's "newly added layers automatically stack on top of all existing layers" → picture-in-picture.
3. Each layer's clip starts at the **current playhead**; playhead does **not** move after a layer import (KineMaster).
4. Images/audio get the **default layer duration** setting (KineMaster: 0.25–15 s, default ~6 s; adjustable per project).
5. Layers may **overlap each other and the main layer freely**; gaps are allowed; no 1-second minimum (frame-accurate for visuals, ms for audio).
6. Drag the layer block horizontally to change start; drag edges to trim; duration also editable as a number (Node Video).
7. **Reorder z-order** by long-press drag of the row (Node Video) or **Bring to Front / Send to Back** buttons (KineMaster) — both change `zIndex` only, never the row position.
8. Layer extras (KineMaster): **Pin** (fix start time), **Keyframes** (position/scale/rotation/opacity), **blend mode**, **opacity**, **chroma key** (video layers), layer **rename** (keep original file name by default — Node Video lesson).
9. **Split** a layer clip at the playhead → two clips; in our v1 both halves stay on the **same layer row** side-by-side (simpler than Node Video's one-layer-per-piece; avoids row clutter).
10. A layer clip may extend past the end of the Main Layer in the data model, but **renders/exports only up to the project duration** (KineMaster rule).

---

## 6. Visual charts — how the finished timeline looks

### Chart 8 — Full timeline layout (gantt)

```mermaid
gantt
    title Our app timeline — Main Layer + auto-stacked Layers (project = 10s from Main Layer)
    dateFormat X
    axisFormat %s
    section MAIN LAYER (row 0)
    Clip A (clip1.mp4)   :0, 5
    Clip B (clip2.mp4)   :5, 5
    section Layer L3 (newest, renders front)
    Text title           :3, 4
    section Layer L2
    PiP video (pip.mp4)  :2, 6
    section Layer L1 (oldest layer)
    Image (photo.jpg)    :0, 6
```

### Chart 9 — Screen layout (ASCII mock)

```
┌───────────────────────────────────────────────┐
│  PREVIEW — composites all layers bottom→top   │
│   ┌─────────────┐                             │
│   │ MAIN video  │  ┌─────────┐                 │
│   │             │  │ PiP L2  │  ← newest layer  │
│   │             │  └─────────┘    on top        │
│   └─────────────┘        "title" L3           │
├───────────────────────────────────────────────┤
│  ▶ 00:07 / 00:10                              │
├───────────────────────────────────────────────┤
│ TIME ───────────────────────────────────────► │
│ MAIN  [ A 0-5 ][ B 5-10 ]                     │  ← row 0, fixed, no gaps
│ L3          [ title 3-7 ]                     │  ← appended below
│ L2     [ pip 2-8 ]                            │  ← appended below
│ L1 [ photo 0-6 ]                              │  ← appended below
├───────────────────────────────────────────────┤
│              [ ⬆ Import ]                     │  ← one button, two choices
└───────────────────────────────────────────────┘
```

### Chart 10 — Render / z-order (how the preview composites)

```mermaid
flowchart BT
    subgraph COMPOSE["Preview composites bottom → top"]
        ML["MAIN LAYER<br/>(backdrop, row 0)"]
        L1["Layer L1 (zIndex 1)"]
        L2["Layer L2 (zIndex 2)"]
        L3["Layer L3 (zIndex 3 — newest = FRONT)"]
    end
    ML --> L1 --> L2 --> L3
    L3 --> OUT([final frame])
```

Row position in the timeline UI (L3 below L2 below L1) is only organizational — z-order is controlled by `zIndex` via drag / Bring to Front / Send to Back.

### Chart 11 — Playhead & project-duration rules

```mermaid
flowchart TD
    A[Import as Main Layer] --> B[clip inserted beside playhead<br/>gaps closed, ripple]
    B --> C[playhead → end of new clip]
    C --> D[project duration = end of last MAIN clip]
    E[Import as Layer] --> F[new row below last layer<br/>clip.start = playhead]
    F --> G[playhead stays put]
    G --> H[new layer zIndex = max+1 → renders on top]
    D --> I[playback & export stop at project duration<br/>layer content past it is ignored]
    H --> I
```

---

## 7. Main Layer vs Layer — the 20 differences (KineMaster, our spec)

| # | Aspect | Main Layer | Layer |
|---|--------|-----------|-------|
| 1 | Row position | Top row (row 0), fixed | New row appended below previous layers |
| 2 | Project duration | Determines it | Does not affect it |
| 3 | Gaps | Not allowed (ripple closes them) | Allowed |
| 4 | Overlap with siblings | Not allowed (only transitions) | Allowed freely |
| 5 | Minimum clip length | 1 second | Frame-accurate (visual) / ms (audio) |
| 6 | Transitions | Yes, between adjacent clips ("+") | No |
| 7 | Insert position | Beside clip under playhead, nearest side | At the playhead |
| 8 | Playhead after import | Jumps to end of new clip | Stays at layer start |
| 9 | Delete/split | Ripple: clips right shift left | No effect on other items |
| 10 | Trim handles | Right edge only (shifts others) | Both edges, independent |
| 11 | Move | Only immediate left/right neighbor | Anywhere on the time axis |
| 12 | Pan & Zoom | Yes | No (scale via preview handles) |
| 13 | Speed control | Yes (min 1 s result) | Yes, unrestricted |
| 14 | Keyframes (position/scale/rotation/opacity) | No | Yes |
| 15 | Blend mode & opacity | No | Yes |
| 16 | Chroma key | No | Yes (video layers) |
| 17 | Rename item | No | Yes (default = original file name) |
| 18 | Bring to Front / Send to Back | No | Yes (changes zIndex only) |
| 19 | Pin to timeline | No | Yes (immune to main-layer ripple moves) |
| 20 | Content past main-layer end | — (defines the end) | Stored, but not played/exported |

Plus the guard rule: **Layer import disabled until the Main Layer has ≥ 1 clip.**

---

## 8. Edge cases the agent must handle

- Import with **empty Main Layer + "Import as Layer"** → option disabled + hint message.
- Import **multiple files as Main Layer** → appended in selection order, playhead ends after the last one.
- Import **multiple files as Layer** → one row per file, all starting at the same playhead, each new one on top (zIndex increasing).
- Main-layer clip shorter than 1 s → reject or clamp with a toast.
- Layer clip dragged past project end → allowed in model, clipped at render/export.
- Split on main layer → ripple; split on layer → both halves on the same row.
- Undo/redo must cover layer creation, import, reorder, pin.
- Project save/load must persist: main clip order, layer rows, `zIndex`, `start`, `srcIn/srcOut`, names.

---

## 9. Implementation checklist (in order)

1. Data model: `Project`, `MainLayer`, `Layer`, `Clip` (+ serialization, section 3).
2. Timeline UI: render Main Layer as fixed row 0; layer rows below; playhead; zoom.
3. Import button + file picker + 2-option dialog ("Import as Main Layer" / "Import as Layer") + guard rule.
4. Main-layer insert logic (beside playhead, ripple, playhead jump, min 1 s, transitions slot).
5. Layer creation logic (new row below, start at playhead, default duration for images, zIndex = max+1).
6. Layer editing: drag block, trim edges, split, delete, duplicate, rename, pin.
7. Reorder: long-press drag + Bring to Front / Send to Back (zIndex only).
8. Preview compositor: render bottom→top by zIndex; clip to project duration; playhead scrubbing.
9. Export: same compositing, full quality, stop at project duration.
10. Persistence (save/load project) + undo/redo.
11. Tests: import flows (single/multi file, both choices), ripple delete, z-order, guard rule, duration clipping.

---

## 10. Open questions (defaults chosen)

- Default layer duration for images: **6 s** (KineMaster default), changeable in project settings (range 0.25–15 s).
- Layer row order vs z-order: we follow **Node Video** (newest row at the bottom of the UI, but newest renders on top). KineMaster's reversed convention is documented in research but not used.
- Split on a layer keeps both halves on the same row (avoids Node Video's clutter problem).

---

## 11. UPDATE (2026-12-04) — Layer System selectable from Settings (one mode at a time)

The user picks **exactly one** layer system in **Settings → Layer System** (radio buttons, mutually exclusive). The choice is stored in app preferences and also shown per-project in project settings (project value overrides the app default).

| Setting value | Import behavior | Timeline behavior |
|---|---|---|
| **KineMaster mode** (default) | Import button → file picker → dialog with **"Import as Main Layer"** / **"Import as Layer"** (section 2–5 apply as written) | Fixed MAIN row 0 + optional layer rows below; layer import disabled until MAIN has a clip |
| **Node Video mode** | Import button → file picker → **no dialog**: every selected file automatically becomes a **new Layer row appended below** the previous ones; newest renders on top (PiP). A "Move to Main Layer" action on a layer puts its clip onto the MAIN row | MAIN/ROOT row still exists as the base; every import stacks one row below another (Node Video stacking) |

Switching modes does **not** convert existing projects — the mode only controls how **new imports** behave and which import UI is shown.

### Chart 12 — Settings screen with the Layer System picker (PNG)

![Settings — Layer System picker](../images/01-settings-layer-system.png)

```
┌─────────────────────────────┐
│  ‹ Settings                 │
│  Project                    │
│  Default layer duration 6s  │
│  Preview quality 50%        │
│  ── Layer System ─────────  │
│  (•) KineMaster mode        │
│      Main Layer + Layers    │
│      Import as Main / Layer │
│  ( ) Node Video mode        │
│      every clip = own row   │
└─────────────────────────────┘
```

### Chart 13 — Import dialog in KineMaster mode (PNG)

![Import dialog — Import as Main Layer / Import as Layer](../images/02-import-dialog.png)

### Chart 14 — Timeline in KineMaster mode (PNG)

![KineMaster mode timeline — MAIN row + layers](../images/03-timeline-kinemaster-mode.png)

### Chart 15 — Timeline in Node Video mode (PNG)

![Node Video mode timeline — auto-stacked layer rows](../images/04-timeline-nodevideo-mode.png)

**Checklist addition:** item 0 — implement **Settings → Layer System** radio (`layerSystemMode: "kinemaster" | "nodevideo"`, persisted; default `"kinemaster"`), and branch the import flow + timeline rendering on it as described above. Everything else in section 9 stays the same; in Node Video mode, skip the dialog (Chart 6 becomes: file picker → directly create layer rows).
