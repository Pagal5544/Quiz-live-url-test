# C++ Render v0.2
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
All tracks can be a constant field or a field suffixed Keys, with rows [seconds, components...] in increasing order. Objects accept position, rotation (degrees, XYZ local Euler; matrix Rz Ry Rx), scale, color (RGBA); camera accepts position, target, fov (vertical degrees). Linear interpolation with endpoint holding. Optional meshKeys: [[seconds,meshIndex], ...] selects pre-baked alternate geometry using step interpolation; useful for baked deformation. World transforms are independent per object; bake parenting before export. Lighting: one directional light, ambient and simple specular shading, opaque/cutout materials only.

Current mobile safety limits: 96 MiB uncompressed ZIP, 1.5 million vertices across meshes, 16 million texture pixels across textures, max texture dimension 4096, 600 seconds, 4096 objects, 2048 meshes. Not a file-size-independent renderer. GLB/FBX/BLEND must be converted to this format; no direct skeletal rig, physics, PBR node graph, transparency sorting, audio or fluid simulation. Bake supported animation into meshes/transforms before packaging.

Create independent sample: python3 cpp-render/tools/make_example.py Example_Animation.zip. Import that file in the app. No sample is bundled inside APK. See Actions for APK artifact. 
