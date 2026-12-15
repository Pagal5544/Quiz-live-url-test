# C++ Render
Android arm64 native OpenGL ES 3 motion-guide prototype. Source in cpp-render/.
The first scene is a procedural underwater crocodile chasing a colorful fish.
The app supports preview and H.264 video export on the phone through MediaCodec.
ZIP format v1: archive containing scene.json at the root; see cpp-render/demo/scene.json.
This initial engine supports the named procedural scene only, not GLB, Blender, arbitrary C++ code or photorealistic water.
GitHub Actions builds a debug APK. No cloud video render.
