# Infusory 3D Model Viewer

An Android application built with Kotlin and Google Filament to render and interact with multiple 3D GLB models simultaneously.

## Screenshots

### All Five Models

![All five models](./screenshots/all_models.png)

### 3D Model Labels

![Model labels](./screenshots/model_labels.png)

### Model Interaction and Overlapping Containers

![Model interaction](./screenshots/model_interactions.png)

## Features

- Render five independent GLB models simultaneously.
- Independent 3D rendering views, cameras and scenes.
- Draggable and resizable model containers.
- Rotate and zoom individual 3D models.
- Switch between container manipulation and model interaction modes.
- Display model component labels using GLB `extras.prop` metadata.
- Draw connector lines between model components and their labels.
- Update label positions dynamically as models rotate and zoom.
- Bring selected model containers to the foreground.
- Close individual models without affecting other running models.
- Handle device orientation changes.

## Models Included

1. Bulb
2. Fiagena
3. Lungs
4. Microscope
5. Solar System

## Technology Stack

| Technology | Purpose |
|---|---|
| Kotlin | Android application development |
| Android SDK | Native Android platform |
| Google Filament 1.73.0 | Real-time 3D rendering |
| gltfio | GLB model loading |
| Android Canvas | 2D component labels and connectors |
| Gradle | Build configuration |

## Interaction Controls

| Gesture / Control | Action |
|---|---|
| One-finger drag | Move model container |
| Two-finger pinch | Resize model container |
| Rotate / Zoom mode | Enable 3D model interaction |
| One-finger drag in model mode | Rotate model |
| Two-finger pinch in model mode | Zoom model |
| Labels button | Show or hide component labels |
| Close button | Remove individual model |

The interaction mode keeps container manipulation and 3D model manipulation separate.

## Rendering Architecture

The application uses a shared Filament engine and renderer with independent rendering components for each model.

Each model instance maintains its own:

- Filament asset
- Scene
- Camera
- Filament view
- Rendering viewport
- Interaction state
- Label overlay

All model views are rendered through a shared Android `SurfaceView`. Their individual viewports are updated according to their corresponding container positions and dimensions.

Component labels are extracted from the GLB node's `extras.prop` metadata. Their world positions are transformed into screen coordinates using the model's camera view and projection matrices. Android Canvas is then used to draw the labels, connector lines and anchor points.

## Project Structure

```text
Infusory3D/
├── app/
│   └── src/
│       └── main/
│           ├── assets/
│           │   └── models/
│           │       ├── Bulb.glb
│           │       ├── Fiagena.glb
│           │       ├── Lungs.glb
│           │       ├── Microscope.glb
│           │       └── solarsystem.glb
│           ├── java/
│           │   └── com/infusory/modelviewer/
│           │       └── MainActivity.kt
│           └── res/
├── screenshots/
│   ├── all-models.png
│   ├── model-labels.png
│   └── model-interaction.png
├── build.gradle.kts
└── settings.gradle.kts
```

## Requirements

- Android Studio
- Android SDK
- Android device or emulator running Android 7.0 (API 24) or later

## Setup and Build

1. Clone the repository:

   ```bash
   git clone https://github.com/iamsag-business/Infusory-3D-Model-Viewer.git
   ```

2. Open the project in Android Studio.
3. Allow Gradle to synchronize dependencies.
4. Connect an Android device or start an emulator.
5. Run the application.

## Performance

The application uses a shared rendering engine and independent model viewports to render multiple models within a single surface.

Performance was tested on a physical Android device with all five models loaded, including model rotation, zooming, container resizing and component labels.

---

**Repository:** [Infusory 3D Model Viewer](https://github.com/iamsag-business/Infusory-3D-Model-Viewer)