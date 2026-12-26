#!/usr/bin/env python3
"""يحوّل شخصيات مكتبة IBRA-3D-LIBRARY (GLB) لملف خفيف .ibm تقراه نسختي الأندرويد والآيفون.
الصيغة: "IBM1" | vcount u32 | icount u32 | jpgLen u32 | vcount×(px,py,pz,nx,ny,nz,u,v) f32 | icount×u16 (+حشو) | jpg
الشخصية: الطول = 1، الرجلين على 0، الوجه باتجاه +Z.
الاستعمال: python3 convert_chars.py <مجلد GLB> <مجلد الإخراج> C01 C02 ... Z01 ...
"""
import io, struct, sys, os
import numpy as np, pygltflib
from PIL import Image

def acc(g, blob, i):
    a = g.accessors[i]; bv = g.bufferViews[a.bufferView]
    comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[a.type]
    dt = {5126: np.float32, 5123: np.uint16, 5125: np.uint32, 5121: np.uint8}[a.componentType]
    off = (bv.byteOffset or 0) + (a.byteOffset or 0)
    stride = bv.byteStride or comps * np.dtype(dt).itemsize
    if stride == comps * np.dtype(dt).itemsize:
        return np.frombuffer(blob, dt, a.count * comps, off).reshape(a.count, comps) if comps > 1 else np.frombuffer(blob, dt, a.count, off)
    raw = np.frombuffer(blob, np.uint8, stride * a.count, off).reshape(a.count, stride)
    return raw[:, :comps * np.dtype(dt).itemsize].copy().view(dt).reshape(a.count, comps)

def quat_mat(q):
    x, y, z, w = q
    return np.array([[1-2*(y*y+z*z), 2*(x*y-z*w), 2*(x*z+y*w)],
                     [2*(x*y+z*w), 1-2*(x*x+z*z), 2*(y*z-x*w)],
                     [2*(x*z-y*w), 2*(y*z+x*w), 1-2*(x*x+y*y)]], np.float32)

def convert(src, dst):
    g = pygltflib.GLTF2().load(src); blob = g.binary_blob()
    node = next(n for n in g.nodes if n.mesh is not None)
    R = quat_mat(node.rotation) if node.rotation else np.eye(3, dtype=np.float32)
    S = np.array(node.scale or [1, 1, 1], np.float32)
    p = g.meshes[node.mesh].primitives[0]
    pos = acc(g, blob, p.attributes.POSITION).astype(np.float32) * S
    nrm = acc(g, blob, p.attributes.NORMAL).astype(np.float32)
    uv = acc(g, blob, p.attributes.TEXCOORD_0).astype(np.float32)
    idx = acc(g, blob, p.indices).astype(np.uint32)
    pos = pos @ R.T; nrm = nrm @ R.T
    nrm /= np.maximum(np.linalg.norm(nrm, axis=1, keepdims=True), 1e-6)
    mn, mx = pos.min(0), pos.max(0)
    h = mx[1] - mn[1]
    pos = (pos - np.array([(mn[0] + mx[0]) / 2, mn[1], (mn[2] + mx[2]) / 2])) / h
    assert len(pos) < 65536, "too many verts"
    m = g.materials[p.material]
    ti = m.pbrMetallicRoughness.baseColorTexture.index
    tx = g.textures[ti]
    srci = tx.source if tx.source is not None else tx.extensions['EXT_texture_webp']['source']
    im = g.images[srci]; bv = g.bufferViews[im.bufferView]
    img = Image.open(io.BytesIO(blob[(bv.byteOffset or 0):(bv.byteOffset or 0) + bv.byteLength])).convert("RGB")
    if max(img.size) > 512: img = img.resize((512, 512), Image.LANCZOS)
    jb = io.BytesIO(); img.save(jb, "JPEG", quality=85); jpg = jb.getvalue()
    verts = np.hstack([pos, nrm, uv]).astype("<f4").tobytes()
    ib = idx.astype("<u2").tobytes()
    if len(ib) % 4: ib += b"\0" * (4 - len(ib) % 4)
    with open(dst, "wb") as f:
        f.write(b"IBM1" + struct.pack("<III", len(pos), len(idx), len(jpg)) + verts + ib + jpg)
    return len(pos), len(idx), os.path.getsize(dst)

if __name__ == "__main__":
    src, out = sys.argv[1], sys.argv[2]
    os.makedirs(out, exist_ok=True)
    for code in sys.argv[3:]:
        print(code, convert(os.path.join(src, code + ".glb"), os.path.join(out, code + ".ibm")))
