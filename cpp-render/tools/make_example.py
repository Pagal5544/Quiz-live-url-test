import json, math, struct, sys, zipfile
# Independent example: a textured-capable cube mesh and a moving camera.
faces=[
 ((1,0,0),[(1,-1,-1),(1,1,-1),(1,1,1),(1,-1,1)]),
 ((-1,0,0),[(-1,-1,1),(-1,1,1),(-1,1,-1),(-1,-1,-1)]),
 ((0,1,0),[(-1,1,-1),(-1,1,1),(1,1,1),(1,1,-1)]),
 ((0,-1,0),[(-1,-1,1),(-1,-1,-1),(1,-1,-1),(1,-1,1)]),
 ((0,0,1),[(-1,-1,1),(1,-1,1),(1,1,1),(-1,1,1)]),
 ((0,0,-1),[(1,-1,-1),(-1,-1,-1),(-1,1,-1),(1,1,-1)])]
uv=[(0,1),(1,1),(1,0),(0,0)]
mesh=bytearray()
for normal, verts in faces:
 for i in (0,1,2,0,2,3):
  mesh.extend(struct.pack('<8f', *verts[i], *normal, *uv[i]))
manifest={
 'format':'cpp-render-v2','name':'Independent test animation','duration':6,
 'background':[.045,.07,.12],
 'camera':{'positionKeys':[[0,0,2,8],[3,2,2,8],[6,0,2,8]],'target':[0,0,0],'fov':45},
 'meshes':[{'file':'meshes/cube.bin'}],
 'objects':[{'mesh':0,'positionKeys':[[0,-1,0,0],[3,1,.5,0],[6,-1,0,0]],'rotationKeys':[[0,0,0,0],[6,180,360,0]],'scale':[.6,.6,.6],'color':[.12,.75,.95,1]},
 {'mesh':0,'position':[0,-1.3,0],'scale':[3,.1,2],'color':[.25,.29,.35,1]}]}
with zipfile.ZipFile(sys.argv[1], 'w', zipfile.ZIP_DEFLATED) as z:
 z.writestr('scene.json',json.dumps(manifest))
 z.writestr('meshes/cube.bin',mesh)
