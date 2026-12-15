# C++ Render v0.4
General-purpose Android arm64 OpenGL ES 3 motion-guide engine. No default scene or topic-specific code. Import a compatible ZIP, preview and export silent H.264 MP4 at 30 FPS on device. The APK build is hosted on GitHub Actions; video rendering is not.

## Package format: cpp-render-v2
ZIP root must contain scene.json. All file names are relative ZIP paths. Mesh data is raw little-endian float32, 8 floats per vertex (x,y,z,nx,ny,nz,u,v); every 3 vertices form a triangle. Use a right-handed, Y-up coordinate system. UV (0,0) is the top left of the decoded PNG/JPEG. Each mesh can optionally specify a texture. Color multiplies the texture. Use normalized normals. No executable code is loaded.

Example manifest:
```json
{
 "format": "cpp-render-v2",
 "name": "Any scene",
 "duration": 10,
 "background": [0.05,0.1,0.15],
 "lightDirection": [-1,2,1],
 "lightColor": [1,1,1],
 "ambient": 0.35,
 "camera": {"position":[0,2,7],"target":[0,0,0],"fov":45},
 "meshes": [{"file":"meshes/object.bin","texture":"textures/object.png"}],
 "objects": [{"mesh":0,"positionKeys":[[0,-1,0,0],[10,1,0,0]],"rotationKeys":[[0,0,0,0],[10,0,360,0]],"scale":[1,1,1],"color":[1,1,1,1]}]
}
```
All tracks can be a constant field or a field suffixed Keys, with rows [seconds, components...] in increasing order. Objects accept position, rotation (degrees, XYZ local Euler; matrix Rz Ry Rx), scale, color (RGBA); camera accepts position, target, fov (vertical degrees). Linear interpolation with endpoint holding. Optional meshKeys: [[seconds,meshIndex], ...] selects pre-baked alternate geometry using step interpolation; useful for baked deformation. World transforms are independent per object; bake parenting before export. Lighting: one directional light, hemispheric ambient, GGX direct-light material shader, optional shadow map, opaque/cutout materials only. v2 imports are retained.

Current mobile safety limits: 96 MiB uncompressed ZIP, 1.5 million vertices across meshes, 24 million unique texture pixels across albedo and normal textures, max texture dimension 4096, 600 seconds, 4096 objects, 2048 meshes. Not a file-size-independent renderer. GLB/FBX/BLEND must be converted to this format; no direct GLB skeletal rig import, physics, full PBR node graph, transparency sorting, audio or fluid simulation. Bake supported animation into meshes/transforms before packaging.

Create independent sample: python3 cpp-render/tools/make_example.py Example_Animation.zip. Import that file in the app. No sample is bundled inside APK. See Actions for APK artifact. 

## v3 additions
Set format to cpp-render-v3. Optional root fields: shadows (default true for v3), shadowRadius (2..100 world units around current camera target), fogDensity (0..1), exposure (0.05..8). Per mesh: roughness (0.055..1), metallic (0..1), normalTexture (relative RGB tangent-space PNG/JPEG), normalStrength (0..3), water (boolean; horizontal opaque water approximation with animated waves, analytic sky reflection and Fresnel highlight). Per object: start/end seconds (visible during [start,end)). v2 files still load; old lighting output may change. Shared identical texture paths use one upload per context. Shadows are a single camera-target-centered 1536-square depth map with 3x3 PCF. No actual scene reflection/refraction, volumetric scattering, strand fur simulation; bake character deformation in package geometry/animation. Phone GPU testing remains required.

## v4 extensibility
Existing v2/v3 packages remain supported. v4 adds optional GPU linear blend skinning, up to 128 joints per rig, four uint8 joint indices and four uint8 weights per vertex (sum 255), parent-first joints with absolute bind positions and world-aligned bind axes. Legacy root rig.json (cpp-skin-v1) is recognized automatically. For multiple rigs, manifest rigs is an array of objects with file (rig JSON path), optional root/rootKeys, jointRotations (joint-name to Euler XYZ degrees), jointRotationKeys (joint-name to ordered [seconds,x,y,z] rows). For a single legacy rig these animation fields live at manifest root. Mesh rig index is inferred from rig meshes mapping or specified explicitly; weights may override the mapping. Object transforms remain independent. No story-specific code. Bind-pose and animated meshes use the same GPU buffers. A rig shared across objects shares its pose.

Optional fragmentShader is a ZIP path to trusted GLSL ES 3.00 source (max 64 KiB). User must enable trusted shaders before import. Fixed vertex interface: highp vec3 world,n; highp vec2 st; highp vec4 shadowCoord; output vec4 frag. Existing material and scene uniforms remain available, plus vec4 effectParams per mesh. Use explicit highp float and int precision. On compile/link failure the built-in shader remains active; if built-in PBR fails, basic textured lighting is attempted. Shadow initialization/link failure disables shadows. Diagnostics can be copied from UI. Custom shader code may be slow or hang GPU; only use trusted packages. No arbitrary native code execution. No arbitrary vertex shader, compute shader, physics engine or direct GLB/BLEND/FBX importer. Actual device tests still required.
