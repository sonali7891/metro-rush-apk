"""
Metro Rush - Procedural Stylized 3D Asset Generator for Blender 5.2+
Exports compact, indexed binary .mbm meshes (OpenGL ES 3.0 Y-up, -Z forward).
Run:
  blender --background --python tools/generate_models.py
"""
import os
import sys
import math
import struct
import bpy
import bmesh
from mathutils import Vector, Matrix, Euler

OUT_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "assets", "models"))
os.makedirs(OUT_DIR, exist_ok=True)


def clear_scene():
    bpy.ops.wm.read_factory_settings(use_empty=True)


def bl_to_gl_pos(v):
    # Blender: X right, Y forward, Z up -> OpenGL: X right, Y up, Z back (-Y forward)
    return (float(v[0]), float(v[2]), float(-v[1]))


def bl_to_gl_nrm(n):
    v = Vector((n[0], n[2], -n[1]))
    if v.length > 1e-6:
        v.normalize()
    return (float(v.x), float(v.y), float(v.z))


class PartBuilder:
    """Collects geometry pieces (in Blender Z-up coords) with per-face vertex colors."""

    def __init__(self, name, pivot=(0.0, 0.0, 0.0), roughness=0.45, metallic=0.0, emission=0.0, textured=False):
        self.name = name
        self.pivot = Vector(pivot)  # Blender coords
        self.roughness = roughness
        self.metallic = metallic
        self.emission = emission
        self.textured = textured
        self.bm = bmesh.new()
        self.color_layer = self.bm.loops.layers.color.new("Col")
        self.uv_layer = self.bm.loops.layers.uv.new("UVMap")

    def _transform_and_paint(self, verts, color, matrix=None, smooth=False, face_list=None):
        verts = [v for v in verts if v.is_valid]
        if matrix is not None:
            bmesh.ops.transform(self.bm, matrix=matrix, verts=verts)
        if face_list is None:
            vset = set(verts)
            face_list = [f for f in self.bm.faces if all(v in vset for v in f.verts)]
        rgba = (color[0], color[1], color[2], 1.0)
        for f in face_list:
            f.smooth = smooth
            for loop in f.loops:
                loop[self.color_layer] = rgba
        return face_list

    def add_box(self, size=(1, 1, 1), loc=(0, 0, 0), rot=(0, 0, 0), color=(1, 1, 1), bevel=0.0, bevel_segs=2, smooth=False):
        res = bmesh.ops.create_cube(self.bm, size=1.0)
        verts = res["verts"]
        mat_scale = Matrix.Diagonal((size[0], size[1], size[2], 1.0))
        bmesh.ops.transform(self.bm, matrix=mat_scale, verts=verts)
        if bevel > 0.0:
            vset = set(verts)
            edges = [e for e in self.bm.edges if e.verts[0] in vset and e.verts[1] in vset]
            bev = bmesh.ops.bevel(
                self.bm,
                geom=edges,
                offset=bevel,
                segments=bevel_segs,
                profile=0.5,
                affect='EDGES',
                clamp_overlap=True,
            )
            verts = [v for v in (set(verts) | set(bev["verts"])) if v.is_valid]
        rot_m = Euler(rot, 'XYZ').to_matrix().to_4x4()
        trans_m = Matrix.Translation(Vector(loc))
        return self._transform_and_paint(verts, color, trans_m @ rot_m, smooth=smooth)

    def add_cylinder(self, radius=0.5, depth=1.0, segs=16, loc=(0, 0, 0), rot=(0, 0, 0), color=(1, 1, 1), radius_top=None, smooth=True, cap=True):
        rt = radius if radius_top is None else radius_top
        res = bmesh.ops.create_cone(
            self.bm,
            cap_ends=cap,
            cap_tris=False,
            segments=segs,
            radius1=radius,
            radius2=rt,
            depth=depth,
        )
        verts = res["verts"]
        rot_m = Euler(rot, 'XYZ').to_matrix().to_4x4()
        trans_m = Matrix.Translation(Vector(loc))
        return self._transform_and_paint(verts, color, trans_m @ rot_m, smooth=smooth)

    def add_sphere(self, radius=0.5, segs=16, rings=10, scale=(1, 1, 1), loc=(0, 0, 0), rot=(0, 0, 0), color=(1, 1, 1), smooth=True):
        res = bmesh.ops.create_uvsphere(self.bm, u_segments=segs, v_segments=rings, radius=radius)
        verts = res["verts"]
        mat_scale = Matrix.Diagonal((scale[0], scale[1], scale[2], 1.0))
        rot_m = Euler(rot, 'XYZ').to_matrix().to_4x4()
        trans_m = Matrix.Translation(Vector(loc))
        return self._transform_and_paint(verts, color, trans_m @ rot_m @ mat_scale, smooth=smooth)

    def add_torus(self, major_r=0.5, minor_r=0.15, major_segs=16, minor_segs=10, arc=math.tau, loc=(0, 0, 0), rot=(0, 0, 0), color=(1, 1, 1), smooth=True):
        closed = abs(arc - math.tau) < 1e-3
        ring_verts = []
        steps = major_segs if closed else major_segs + 1
        for i in range(steps):
            theta = (i / major_segs) * arc
            ct, st = math.cos(theta), math.sin(theta)
            ring = []
            for j in range(minor_segs):
                phi = (j / minor_segs) * math.tau
                cp, sp = math.cos(phi), math.sin(phi)
                r = major_r + minor_r * cp
                x = r * ct
                y = r * st
                z = minor_r * sp
                ring.append(self.bm.verts.new((x, y, z)))
            ring_verts.append(ring)
        faces = []
        count = major_segs
        for i in range(count):
            r0 = ring_verts[i]
            r1 = ring_verts[(i + 1) % len(ring_verts)]
            for j in range(minor_segs):
                jn = (j + 1) % minor_segs
                faces.append(self.bm.faces.new((r0[j], r1[j], r1[jn], r0[jn])))
        if not closed:
            faces.append(self.bm.faces.new(list(reversed(ring_verts[0]))))
            faces.append(self.bm.faces.new(ring_verts[-1]))
        all_v = [v for r in ring_verts for v in r]
        rot_m = Euler(rot, 'XYZ').to_matrix().to_4x4()
        trans_m = Matrix.Translation(Vector(loc))
        return self._transform_and_paint(all_v, color, trans_m @ rot_m, smooth=smooth, face_list=faces)

    def add_prism(self, profile_yz, x_half=1.0, loc=(0, 0, 0), color=(1, 1, 1), smooth=False):
        """Extrude a 2D polygon in (y, z) plane along X from -x_half to +x_half."""
        left_v = [self.bm.verts.new((-x_half + loc[0], y + loc[1], z + loc[2])) for (y, z) in profile_yz]
        right_v = [self.bm.verts.new((x_half + loc[0], y + loc[1], z + loc[2])) for (y, z) in profile_yz]
        n = len(profile_yz)
        faces = []
        faces.append(self.bm.faces.new(list(reversed(left_v))))
        faces.append(self.bm.faces.new(right_v))
        for i in range(n):
            j = (i + 1) % n
            faces.append(self.bm.faces.new((left_v[i], left_v[j], right_v[j], right_v[i])))
        bmesh.ops.recalc_face_normals(self.bm, faces=faces)
        return self._transform_and_paint(left_v + right_v, color, smooth=smooth, face_list=faces)

    def add_triangle_strip_color(self):
        pass

    def finalize_bytes(self):
        # Move vertices relative to pivot
        if self.pivot.length > 1e-6:
            bmesh.ops.translate(self.bm, vec=-self.pivot, verts=self.bm.verts)
        bmesh.ops.recalc_face_normals(self.bm, faces=self.bm.faces)
        bmesh.ops.triangulate(self.bm, faces=self.bm.faces, quad_method='BEAUTY', ngon_method='BEAUTY')

        # Compute crisp per-corner normals (smooth faces share vertex normals, flat faces use face normal)
        self.bm.verts.ensure_lookup_table()
        self.bm.faces.ensure_lookup_table()

        verts_out = []
        indices_out = []
        vmap = {}

        # Precompute smooth normals per vertex from smooth-flagged faces only
        smooth_n = {}
        for v in self.bm.verts:
            acc = Vector((0, 0, 0))
            for f in v.link_faces:
                if f.smooth:
                    acc += f.normal * max(f.calc_area(), 1e-6)
            if acc.length > 1e-6:
                acc.normalize()
            smooth_n[v.index] = acc

        for f in self.bm.faces:
            for loop in f.loops:
                v = loop.vert
                pos = bl_to_gl_pos(v.co)
                if f.smooth and smooth_n[v.index].length > 1e-6:
                    nrm = bl_to_gl_nrm(smooth_n[v.index])
                else:
                    nrm = bl_to_gl_nrm(f.normal)
                uv = loop[self.uv_layer].uv
                col = loop[self.color_layer]
                key = (
                    round(pos[0], 4), round(pos[1], 4), round(pos[2], 4),
                    round(nrm[0], 3), round(nrm[1], 3), round(nrm[2], 3),
                    round(float(uv[0]), 4), round(float(uv[1]), 4),
                    round(float(col[0]), 3), round(float(col[1]), 3), round(float(col[2]), 3),
                )
                idx = vmap.get(key)
                if idx is None:
                    idx = len(verts_out)
                    vmap[key] = idx
                    verts_out.append((pos[0], pos[1], pos[2], nrm[0], nrm[1], nrm[2],
                                      float(uv[0]), float(uv[1]),
                                      float(col[0]), float(col[1]), float(col[2])))
                indices_out.append(idx)

        self.bm.free()

        buf = bytearray()
        name_b = self.name.encode("utf-8")
        buf += struct.pack("<H", len(name_b)) + name_b
        buf += struct.pack("<B", 1 if self.textured else 0)
        piv_gl = bl_to_gl_pos(self.pivot)
        buf += struct.pack("<3f", piv_gl[0], piv_gl[1], piv_gl[2])
        buf += struct.pack("<4f", 1.0, 1.0, 1.0, 1.0)
        buf += struct.pack("<3f", self.roughness, self.metallic, self.emission)
        buf += struct.pack("<I", len(verts_out))
        for vx in verts_out:
            buf += struct.pack("<11f", *vx)
        buf += struct.pack("<I", len(indices_out))
        for ix in indices_out:
            buf += struct.pack("<I", ix)
        return bytes(buf), len(verts_out), len(indices_out) // 3


def save_mbm(filename, parts):
    path = os.path.join(OUT_DIR, filename)
    blob = bytearray(b"MBM1")
    blob += struct.pack("<I", len(parts))
    total_tris = 0
    for p in parts:
        pb, vc, tc = p.finalize_bytes()
        blob += pb
        total_tris += tc
    with open(path, "wb") as f:
        f.write(blob)
    print(f"[MBM] {filename}: {len(parts)} parts, {total_tris} tris, {len(blob)/1024:.1f} KB")


# ---------------------------------------------------------------------------
# Color palette helpers (vivid Subway-Surfers stylized tones!)
# ---------------------------------------------------------------------------
def rgb(hex_str):
    h = hex_str.lstrip("#")
    return (int(h[0:2], 16) / 255.0, int(h[2:4], 16) / 255.0, int(h[4:6], 16) / 255.0)


# ---------------------------------------------------------------------------
# 1. RUNNER HERO (articulated parts, facing Blender +Y -> OpenGL -Z!)
# ---------------------------------------------------------------------------
def build_runner():
    SKIN = rgb("#F4BE94")
    HAIR = rgb("#4A2A1A")
    EYE_DARK = rgb("#1A1F2C")
    WHITE = rgb("#F8FAFC")
    HOODIE = rgb("#FFFFFF")     # tinted dynamically by skin color! (default Crimson)
    JEANS = rgb("#254A8A")
    CUFF = rgb("#1B2D52")
    CAP_MAIN = rgb("#FFFFFF")   # tinted dynamically by skin accent!
    BACKPACK = rgb("#2B3448")
    ZIP = rgb("#FFD43B")
    SHOE_SOLE = rgb("#F5F7FA")
    SHOE_BODY = rgb("#E63946")

    # Torso (pivot at hips y=0.80 in GL -> z=0.80 in Blender)
    torso = PartBuilder("torso", pivot=(0, 0, 0.82), roughness=0.58)
    # Pelvis / waist
    torso.add_box((0.40, 0.24, 0.16), loc=(0, 0, 0.82), color=JEANS, bevel=0.05, bevel_segs=2, smooth=True)
    # Hoodie chest/body (tinted via part name 'torso_tint' or we put tintable hoodie as separate part!)
    torso.add_box((0.36, 0.22, 0.08), loc=(0, 0, 0.90), color=ZIP, bevel=0.02, smooth=True)  # waistband accent
    # Backpack on back (-Y in Blender -> +Z in OpenGL!)
    torso.add_box((0.32, 0.17, 0.36), loc=(0, -0.20, 1.09), color=BACKPACK, bevel=0.05, bevel_segs=2, smooth=True)
    torso.add_box((0.26, 0.06, 0.14), loc=(0, -0.28, 1.01), color=rgb("#FF8C00"), bevel=0.02, smooth=True)
    torso.add_box((0.24, 0.03, 0.03), loc=(0, -0.28, 1.15), color=ZIP, bevel=0.008)
    # Shoulder straps
    for sx in (-0.12, 0.12):
        torso.add_box((0.05, 0.26, 0.04), loc=(sx, -0.02, 1.28), color=BACKPACK, bevel=0.01)

    hoodie = PartBuilder("hoodie", pivot=(0, 0, 0.82), roughness=0.62)
    hoodie.add_box((0.46, 0.28, 0.44), loc=(0, 0, 1.09), color=HOODIE, bevel=0.07, bevel_segs=2, smooth=True)
    # Hood resting behind neck
    hoodie.add_box((0.32, 0.22, 0.14), loc=(0, -0.10, 1.32), color=HOODIE, bevel=0.05, smooth=True)
    # Front kangaroo pocket
    hoodie.add_box((0.28, 0.06, 0.14), loc=(0, 0.14, 1.00), color=rgb("#EAEAEA"), bevel=0.02, smooth=True)

    # White hood drawstrings
    for sx in (-0.06, 0.06):
        torso.add_cylinder(0.012, 0.16, segs=6, loc=(sx, 0.145, 1.22), rot=(0.12, 0, 0), color=WHITE)

    # Head (pivot at neck z=1.34)
    head = PartBuilder("head", pivot=(0, 0, 1.34), roughness=0.52)
    head.add_cylinder(0.075, 0.12, segs=10, loc=(0, 0, 1.36), color=SKIN)
    head.add_sphere(0.205, segs=16, rings=12, scale=(0.96, 1.0, 1.06), loc=(0, 0, 1.54), color=SKIN)
    # Hair tuft under front of cap
    head.add_box((0.28, 0.16, 0.10), loc=(0, 0.10, 1.62), rot=(0.25, 0, 0), color=HAIR, bevel=0.03, smooth=True)
    head.add_box((0.34, 0.18, 0.14), loc=(0, -0.06, 1.50), color=HAIR, bevel=0.04, smooth=True)
    # Ears
    for sx in (-0.19, 0.19):
        head.add_sphere(0.045, segs=8, rings=6, scale=(0.6, 0.9, 1.1), loc=(sx, -0.01, 1.52), color=SKIN)
    # Expressive eyes (facing +Y in Blender -> -Z in GL)
    for sx in (-0.075, 0.075):
        head.add_sphere(0.032, segs=10, rings=8, scale=(1.0, 0.65, 1.15), loc=(sx, 0.185, 1.55), color=WHITE)
        head.add_sphere(0.020, segs=8, rings=6, scale=(1.0, 0.6, 1.1), loc=(sx, 0.203, 1.55), color=EYE_DARK)
        # Brows
        head.add_box((0.065, 0.025, 0.018), loc=(sx, 0.192, 1.605), rot=(0, -0.15 if sx < 0 else 0.15, 0), color=HAIR, bevel=0.006)
    # Nose & grin
    head.add_sphere(0.028, segs=8, rings=6, loc=(0, 0.205, 1.505), color=rgb("#EBA578"))
    head.add_box((0.09, 0.02, 0.02), loc=(0, 0.188, 1.445), rot=(0, 0.08, 0), color=WHITE, bevel=0.005)

    # Cap (separate tintable part attached to head pivot!)
    cap = PartBuilder("cap", pivot=(0, 0, 1.34), roughness=0.45)
    cap.add_sphere(0.218, segs=16, rings=10, scale=(1.0, 1.04, 0.70), loc=(0, -0.01, 1.63), color=CAP_MAIN)
    # Backwards visor pointing -Y (toward camera!)
    cap.add_box((0.29, 0.22, 0.032), loc=(0, -0.22, 1.60), rot=(-0.18, 0, 0), color=CAP_MAIN, bevel=0.014, smooth=True)
    # Button on top
    cap.add_sphere(0.028, segs=8, rings=6, loc=(0, -0.01, 1.78), color=WHITE)

    # Arms (pivot at shoulder ±0.27, 0, 1.24)
    def make_arm(name, side):
        px = side * 0.28
        a_sleeve = PartBuilder(name + "_sleeve", pivot=(px, 0, 1.24), roughness=0.60)
        a_sleeve.add_sphere(0.085, segs=10, rings=8, loc=(px, 0, 1.24), color=HOODIE)
        a_sleeve.add_cylinder(0.072, 0.26, segs=10, loc=(px + side * 0.02, 0, 1.10), rot=(0, -side * 0.12, 0), color=HOODIE)
        a_sleeve.add_cylinder(0.058, 0.22, segs=10, loc=(px + side * 0.04, 0.03, 0.90), rot=(-0.22, 0, 0), color=HOODIE)

        a_hand = PartBuilder(name + "_hand", pivot=(px, 0, 1.24), roughness=0.50)
        a_hand.add_cylinder(0.064, 0.05, segs=10, loc=(px + side * 0.04, 0.04, 0.80), color=WHITE)
        a_hand.add_sphere(0.058, segs=10, rings=8, loc=(px + side * 0.04, 0.055, 0.74), color=SKIN)
        return a_sleeve, a_hand

    al_s, al_h = make_arm("arm_l", -1)
    ar_s, ar_h = make_arm("arm_r", 1)

    # Legs (pivot at hip ±0.12, 0, 0.74, sole bottoms strictly at z=0.0!)
    def make_leg(name, side):
        px = side * 0.125
        leg = PartBuilder(name, pivot=(px, 0, 0.74), roughness=0.55)
        # Upper + lower jeans
        leg.add_cylinder(0.095, 0.34, segs=12, loc=(px, 0, 0.56), color=JEANS)
        leg.add_sphere(0.088, segs=10, rings=8, loc=(px, 0.01, 0.40), color=JEANS)
        leg.add_cylinder(0.082, 0.28, segs=12, loc=(px, 0, 0.25), color=JEANS)
        leg.add_cylinder(0.088, 0.06, segs=12, loc=(px, 0, 0.13), color=CUFF)
        # Chunky sneaker (sole strictly at z=0.0 -> 0.055)
        leg.add_box((0.155, 0.29, 0.055), loc=(px, 0.06, 0.0275), color=SHOE_SOLE, bevel=0.02, bevel_segs=2, smooth=True)
        leg.add_box((0.140, 0.25, 0.095), loc=(px, 0.045, 0.095), color=SHOE_BODY, bevel=0.025, bevel_segs=2, smooth=True)
        leg.add_box((0.135, 0.09, 0.04), loc=(px, 0.13, 0.075), color=WHITE, bevel=0.012, smooth=True)
        return leg

    leg_l = make_leg("leg_l", -1)
    leg_r = make_leg("leg_r", 1)

    save_mbm("runner.mbm", [torso, hoodie, head, cap, al_s, al_h, ar_s, ar_h, leg_l, leg_r])


# ---------------------------------------------------------------------------
# 2. INSPECTOR GUARD (chasing behind!) + CUTE PUP
# ---------------------------------------------------------------------------
def build_guard():
    NAVY = rgb("#1D3557")
    NAVY_DARK = rgb("#122238")
    SHIRT = rgb("#457B9D")
    GOLD = rgb("#FFD166")
    SKIN = rgb("#E5B28C")
    STACHE = rgb("#5C3D2E")
    WHITE = rgb("#F8FAFC")
    BOOT = rgb("#1F242D")
    BATON = rgb("#2A2F3A")

    torso = PartBuilder("torso", pivot=(0, 0, 0.84), roughness=0.58)
    # Slightly portly chunky inspector torso
    torso.add_sphere(0.32, segs=14, rings=10, scale=(1.02, 0.82, 1.02), loc=(0, 0, 1.12), color=NAVY)
    torso.add_box((0.50, 0.36, 0.34), loc=(0, 0, 0.94), color=NAVY_DARK, bevel=0.06, smooth=True)
    # Belt + gold buckle
    torso.add_box((0.54, 0.40, 0.06), loc=(0, 0, 0.92), color=BOOT, bevel=0.01)
    torso.add_box((0.10, 0.05, 0.08), loc=(0, 0.21, 0.92), color=GOLD, bevel=0.01)
    # Shirt V + badge + tie
    torso.add_box((0.18, 0.08, 0.22), loc=(0, 0.22, 1.24), color=SHIRT, bevel=0.02)
    torso.add_box((0.05, 0.03, 0.18), loc=(0, 0.255, 1.20), color=NAVY_DARK)
    torso.add_sphere(0.04, segs=8, rings=6, scale=(1.0, 0.4, 1.1), loc=(0.14, 0.245, 1.22), color=GOLD)

    head = PartBuilder("head", pivot=(0, 0, 1.40), roughness=0.52)
    head.add_sphere(0.22, segs=14, rings=10, scale=(1.0, 1.0, 1.05), loc=(0, 0, 1.59), color=SKIN)
    # Big mustache
    head.add_box((0.20, 0.07, 0.055), loc=(0, 0.20, 1.525), color=STACHE, bevel=0.02, smooth=True)
    # Eyes
    for sx in (-0.075, 0.075):
        head.add_sphere(0.028, segs=8, rings=6, loc=(sx, 0.195, 1.63), color=WHITE)
        head.add_sphere(0.016, segs=8, rings=6, loc=(sx, 0.215, 1.63), color=BOOT)
    # Police visor cap
    head.add_cylinder(0.235, 0.10, segs=14, loc=(0, 0, 1.77), color=NAVY)
    head.add_cylinder(0.255, 0.06, segs=14, loc=(0, 0, 1.82), color=NAVY, radius_top=0.23)
    head.add_box((0.30, 0.20, 0.028), loc=(0, 0.20, 1.72), rot=(0.18, 0, 0), color=BOOT, bevel=0.01)
    head.add_sphere(0.036, segs=8, rings=6, scale=(1.0, 0.4, 1.1), loc=(0, 0.24, 1.80), color=GOLD)

    def arm(name, side, baton=False):
        px = side * 0.34
        p = PartBuilder(name, pivot=(px, 0, 1.28), roughness=0.55)
        p.add_cylinder(0.088, 0.34, segs=10, loc=(px + side * 0.03, 0, 1.08), rot=(0, -side * 0.14, 0), color=NAVY)
        p.add_sphere(0.068, segs=8, rings=6, loc=(px + side * 0.05, 0.04, 0.88), color=SKIN)
        if baton:
            p.add_cylinder(0.028, 0.42, segs=8, loc=(px + side * 0.06, 0.20, 0.90), rot=(1.35, 0, 0), color=BATON)
            p.add_sphere(0.032, segs=8, rings=6, loc=(px + side * 0.06, 0.40, 0.94), color=GOLD)
        return p

    def leg(name, side):
        px = side * 0.145
        p = PartBuilder(name, pivot=(px, 0, 0.78), roughness=0.55)
        p.add_cylinder(0.11, 0.56, segs=10, loc=(px, 0, 0.46), color=NAVY_DARK)
        p.add_box((0.16, 0.28, 0.12), loc=(px, 0.05, 0.06), color=BOOT, bevel=0.025, smooth=True)
        return p

    save_mbm("guard.mbm", [torso, head, arm("arm_l", -1), arm("arm_r", 1, baton=True), leg("leg_l", -1), leg("leg_r", 1)])


def build_dog():
    FUR = rgb("#C68B59")
    DARK = rgb("#6D4525")
    NOSE = rgb("#1A1F2C")
    COLLAR = rgb("#E63946")

    body = PartBuilder("body", pivot=(0, 0, 0.34), roughness=0.72)
    body.add_box((0.28, 0.56, 0.26), loc=(0, 0, 0.34), color=FUR, bevel=0.07, bevel_segs=2, smooth=True)
    body.add_box((0.30, 0.06, 0.28), loc=(0, 0.22, 0.38), color=COLLAR, bevel=0.015, smooth=True)
    # Head
    body.add_sphere(0.17, segs=12, rings=8, scale=(1.0, 1.15, 0.95), loc=(0, 0.34, 0.50), color=FUR)
    body.add_box((0.12, 0.16, 0.09), loc=(0, 0.49, 0.46), color=rgb("#E5B88B"), bevel=0.03, smooth=True)
    body.add_sphere(0.038, segs=8, rings=6, loc=(0, 0.56, 0.48), color=NOSE)
    for sx in (-0.15, 0.15):
        body.add_box((0.06, 0.10, 0.20), loc=(sx, 0.28, 0.44), rot=(0.25, side_tilt := (0.25 * (1 if sx > 0 else -1)), 0), color=DARK, bevel=0.02, smooth=True)
        body.add_sphere(0.024, segs=8, rings=6, loc=(sx * 0.45, 0.46, 0.55), color=NOSE)
    # Tail
    tail = PartBuilder("tail", pivot=(0, -0.26, 0.40), roughness=0.7)
    tail.add_cylinder(0.038, 0.24, segs=8, loc=(0, -0.34, 0.50), rot=(-0.65, 0, 0), color=DARK, radius_top=0.018)

    def paw(name, sx, sy):
        p = PartBuilder(name, pivot=(sx, sy, 0.24), roughness=0.7)
        p.add_cylinder(0.048, 0.24, segs=8, loc=(sx, sy, 0.12), color=FUR)
        p.add_sphere(0.052, segs=8, rings=6, scale=(1.0, 1.3, 0.7), loc=(sx, sy + 0.02, 0.03), color=DARK)
        return p

    save_mbm("dog.mbm", [body, tail, paw("leg_fl", -0.09, 0.19), paw("leg_fr", 0.09, 0.19),
                         paw("leg_bl", -0.09, -0.19), paw("leg_br", 0.09, -0.19)])


# ---------------------------------------------------------------------------
# 3. SUBWAY TRAIN CAR (width 2.08, height 2.95, length 12.0, tintable 'paint'!)
# ---------------------------------------------------------------------------
def build_train_car():
    GLASS = rgb("#1D324A")
    GLASS_HI = rgb("#5285B5")
    ROOF = rgb("#D6DCE5")
    STRIPE = rgb("#FFD43B")
    STEEL = rgb("#3A4252")
    WHEEL = rgb("#20242E")
    HEADLIGHT = rgb("#FFF7B2")
    TAILLIGHT = rgb("#FF4242")
    BUMPER = rgb("#FF9F1C")
    DOOR_SEAM = rgb("#1A2230")

    # Neutral white body -> multiplied dynamically by livery tint color!
    paint = PartBuilder("paint", pivot=(0, 0, 0), roughness=0.28, metallic=0.18)
    paint.add_box((2.06, 11.86, 2.38), loc=(0, 0, 1.54), color=rgb("#FFFFFF"), bevel=0.16, bevel_segs=2, smooth=True)

    trim = PartBuilder("trim", pivot=(0, 0, 0), roughness=0.32, metallic=0.35)
    # Roof cap + AC vents
    trim.add_box((1.90, 11.40, 0.24), loc=(0, 0, 2.83), color=ROOF, bevel=0.08, bevel_segs=2, smooth=True)
    for ay in (-3.2, 0.0, 3.2):
        trim.add_box((1.15, 1.55, 0.16), loc=(0, ay, 2.92), color=rgb("#A5B0C0"), bevel=0.03)
    # Yellow lower livery stripe on both sides
    for sx in (-1.035, 1.035):
        trim.add_box((0.03, 11.50, 0.24), loc=(sx, 0, 0.88), color=STRIPE)
        # Side passenger windows (5 per side)
        for wy in (-4.4, -2.2, 0.0, 2.2, 4.4):
            trim.add_box((0.04, 1.48, 0.88), loc=(sx, wy, 1.84), color=GLASS, bevel=0.02)
            trim.add_box((0.048, 0.30, 0.68), loc=(sx, wy - 0.35, 1.86), color=GLASS_HI)
        # Sliding door seams
        for dy in (-3.3, 1.1):
            trim.add_box((0.035, 0.90, 1.95), loc=(sx, dy, 1.42), color=DOOR_SEAM, bevel=0.01)
            trim.add_box((0.042, 0.72, 0.74), loc=(sx, dy, 1.82), color=GLASS)
    # Front (-Y in Blender -> +Z facing camera!) AND rear windshield & details
    for end_s in (-1.0, 1.0):
        ey = end_s * 5.93
        # Windshield
        trim.add_box((1.62, 0.08, 0.96), loc=(0, ey, 1.88), color=GLASS, bevel=0.03)
        trim.add_box((0.40, 0.09, 0.76), loc=(-0.42, ey + end_s * 0.01, 1.90), color=GLASS_HI)
        # Stripe band across nose
        trim.add_box((1.96, 0.09, 0.22), loc=(0, ey, 0.92), color=STRIPE)
        # Heavy orange/steel cowcatcher bumper
        trim.add_box((2.00, 0.26, 0.34), loc=(0, ey + end_s * 0.08, 0.44), color=BUMPER, bevel=0.05)
        # Destination marquee bar
        trim.add_box((1.10, 0.06, 0.20), loc=(0, ey, 2.52), color=rgb("#121926"))
        trim.add_box((0.92, 0.07, 0.12), loc=(0, ey + end_s * 0.005, 2.52), color=rgb("#47F0A5"))
        # Corner wipers/frame trim
        trim.add_box((0.06, 0.10, 0.48), loc=(-0.22, ey + end_s * 0.02, 1.62), rot=(0, 0.35, 0), color=STEEL)
    # Undercarriage & 4 wheel bogies resting on rail top (z=0.0!)
    trim.add_box((1.72, 11.40, 0.28), loc=(0, 0, 0.30), color=STEEL)
    for wy in (-4.4, -3.1, 3.1, 4.4):
        for sx in (-0.82, 0.82):
            trim.add_cylinder(0.26, 0.16, segs=12, loc=(sx, wy, 0.26), rot=(0, math.pi / 2, 0), color=WHEEL)

    # Emissive twin headlights (front faces camera = Blender -Y -> OpenGL +Z!)
    lights = PartBuilder("lights", pivot=(0, 0, 0), roughness=0.1, emission=1.6)
    for sx in (-0.64, 0.64):
        lights.add_cylinder(0.14, 0.10, segs=12, loc=(sx, -5.94, 0.92), rot=(math.pi / 2, 0, 0), color=HEADLIGHT)
        lights.add_cylinder(0.10, 0.10, segs=10, loc=(sx, 5.94, 0.92), rot=(math.pi / 2, 0, 0), color=TAILLIGHT)

    save_mbm("train_car.mbm", [paint, trim, lights])


# ---------------------------------------------------------------------------
# 4. RAMP TRAIN CAR (climbable wedge from z_gl=+6.0 y=0 up to z_gl=+1.0 y=2.95)
#    In Blender coords: front faces -Y! Ramp slopes from y=-6.0,z=0 -> y=-1.0,z=2.95!
# ---------------------------------------------------------------------------
def build_train_ramp():
    YELLOW = rgb("#FFD43B")
    DARK = rgb("#262D3A")
    STEEL = rgb("#64748B")
    GLASS = rgb("#1D324A")
    ROOF = rgb("#D6DCE5")
    STRIPE = rgb("#FF5C39")

    paint = PartBuilder("paint", pivot=(0, 0, 0), roughness=0.35, metallic=0.15)
    # Rear flat car body from y=-1.0 to y=+6.0 (length 7.0)
    paint.add_box((2.06, 7.0, 2.72), loc=(0, 2.5, 1.56), color=rgb("#FFFFFF"), bevel=0.10, smooth=True)

    trim = PartBuilder("trim", pivot=(0, 0, 0), roughness=0.38, metallic=0.30)
    # Roof
    trim.add_box((1.92, 6.9, 0.18), loc=(0, 2.5, 2.86), color=ROOF, bevel=0.05)
    # Solid steel wedge ramp from y=-6.0 (z=0.0) to y=-1.0 (z=2.95)
    # Note: width 2.04 (x_half=1.02)
    profile = [(-6.0, 0.0), (-1.0, 0.0), (-1.0, 2.95), (-6.0, 0.06)]
    trim.add_prism(profile, x_half=1.02, color=DARK, smooth=False)
    # Bright yellow chevron grip bars up the ramp!
    for i in range(7):
        t = (i + 0.5) / 7.0
        ry = -6.0 + t * 5.0
        rz = t * 2.95 + 0.03
        slope_ang = math.atan2(2.95, 5.0)
        trim.add_box((1.72, 0.34, 0.05), loc=(0, ry, rz), rot=(slope_ang, 0, 0), color=YELLOW if i % 2 == 0 else STRIPE)
    # Side guard rails on ramp
    slope_len = math.hypot(5.0, 2.95)
    slope_ang = math.atan2(2.95, 5.0)
    for sx in (-0.98, 0.98):
        trim.add_box((0.10, slope_len, 0.24), loc=(sx, -3.5, 1.56), rot=(slope_ang, 0, 0), color=YELLOW, bevel=0.02)
    # Windows on rear body
    for sx in (-1.035, 1.035):
        for wy in (0.6, 2.6, 4.6):
            trim.add_box((0.04, 1.35, 0.85), loc=(sx, wy, 1.85), color=GLASS, bevel=0.02)
    # Wheels under rear section
    for wy in (0.4, 4.6):
        for sx in (-0.82, 0.82):
            trim.add_cylinder(0.26, 0.16, segs=12, loc=(sx, wy, 0.26), rot=(0, math.pi / 2, 0), color=DARK)
    # Arrow chevron sign decal hint at base of ramp
    trim.add_box((1.88, 0.22, 0.12), loc=(0, -5.92, 0.08), color=STEEL)
    save_mbm("train_ramp.mbm", [paint, trim])


# ---------------------------------------------------------------------------
# 5. BARRIERS (jump / roll / full)
# ---------------------------------------------------------------------------
def build_barriers():
    RED = rgb("#E63946")
    YELLOW = rgb("#FFD43B")
    ORANGE = rgb("#FF6B2B")
    WHITE = rgb("#F8FAFC")
    STEEL = rgb("#3A4252")
    AMBER = rgb("#FFB703")

    # JUMP barrier (low hurdle: height 0.95m, clearly jumpable!)
    bj = PartBuilder("body", pivot=(0, 0, 0), roughness=0.38)
    for sx in (-0.92, 0.92):
        bj.add_box((0.12, 0.12, 0.92), loc=(sx, 0, 0.46), color=STEEL, bevel=0.02)
        bj.add_box((0.20, 0.56, 0.10), loc=(sx, 0, 0.05), color=RED, bevel=0.02)
    # Striped hurdle board
    for i in range(6):
        x0 = -0.82 + i * 0.328
        bj.add_box((0.325, 0.14, 0.34), loc=(x0, 0, 0.72), color=WHITE if i % 2 == 0 else RED, bevel=0.015)
    # Top bright yellow edge bar so silhouette pops instantly!
    bj.add_box((2.10, 0.18, 0.11), loc=(0, 0, 0.92), color=YELLOW, bevel=0.025, smooth=True)
    save_mbm("barrier_jump.mbm", [bj])

    # ROLL barrier (high overhead board: clearance 1.25m under board!)
    br = PartBuilder("body", pivot=(0, 0, 0), roughness=0.38)
    for sx in (-0.98, 0.98):
        br.add_box((0.14, 0.16, 2.55), loc=(sx, 0, 1.275), color=STEEL, bevel=0.02)
        br.add_box((0.24, 0.54, 0.12), loc=(sx, 0, 0.06), color=ORANGE, bevel=0.02)
    # Main wide overhead hazard board from z=1.28 to z=2.30
    br.add_box((2.12, 0.18, 0.96), loc=(0, 0, 1.80), color=RED, bevel=0.03)
    for i in range(6):
        x0 = -0.82 + i * 0.328
        br.add_box((0.24, 0.21, 0.22), loc=(x0, 0, 1.44), color=YELLOW if i % 2 == 0 else WHITE)
    # Bold white downward arrow in center signaling ROLL!
    br.add_box((0.18, 0.22, 0.34), loc=(0, 0, 1.98), color=WHITE)
    br.add_box((0.36, 0.22, 0.14), loc=(-0.10, 0, 1.76), rot=(0, 0.65, 0), color=WHITE)
    br.add_box((0.36, 0.22, 0.14), loc=(0.10, 0, 1.76), rot=(0, -0.65, 0), color=WHITE)
    # Beacons
    bl = PartBuilder("lights", pivot=(0, 0, 0), roughness=0.1, emission=1.4)
    for sx in (-0.98, 0.98):
        bl.add_sphere(0.11, segs=10, rings=8, loc=(sx, 0, 2.62), color=AMBER)
    save_mbm("barrier_roll.mbm", [br, bl])

    # FULL barrier (solid wall -> MUST change lane!)
    bf = PartBuilder("body", pivot=(0, 0, 0), roughness=0.40)
    for sx in (-0.98, 0.98):
        bf.add_box((0.15, 0.22, 2.30), loc=(sx, 0, 1.15), color=STEEL, bevel=0.02)
        bf.add_box((0.24, 0.56, 0.12), loc=(sx, 0, 0.06), color=YELLOW, bevel=0.02)
    for row_z in (0.58, 1.25, 1.92):
        for i in range(5):
            x0 = -0.80 + i * 0.40
            bf.add_box((0.395, 0.18, 0.46), loc=(x0, 0, row_z), color=ORANGE if (i + int(row_z)) % 2 == 0 else WHITE, bevel=0.02)
    save_mbm("barrier_full.mbm", [bf])


# ---------------------------------------------------------------------------
# 6. COIN, HOVERBOARD, AND POWER-UPS
# ---------------------------------------------------------------------------
def build_coin():
    GOLD = rgb("#FFD43B")
    GOLD_DEEP = rgb("#F59F00")
    GOLD_HI = rgb("#FFF3BF")

    c = PartBuilder("coin", pivot=(0, 0, 0), roughness=0.18, metallic=0.88, emission=0.22)
    # Outer rim facing camera (Blender Y axis -> GL Z axis)
    c.add_cylinder(0.36, 0.095, segs=20, loc=(0, 0, 0), rot=(math.pi / 2, 0, 0), color=GOLD_DEEP)
    c.add_cylinder(0.28, 0.11, segs=20, loc=(0, 0, 0), rot=(math.pi / 2, 0, 0), color=GOLD)
    c.add_torus(0.32, 0.055, major_segs=20, minor_segs=8, rot=(math.pi / 2, 0, 0), color=GOLD_HI)
    # Embossed diamond star center
    c.add_box((0.18, 0.135, 0.18), loc=(0, 0, 0), rot=(0, math.pi / 4, 0), color=GOLD_HI, bevel=0.015)
    save_mbm("coin.mbm", [c])


def build_hoverboard():
    CYAN = rgb("#00F0FF")
    DARK = rgb("#1B2436")
    MAGENTA = rgb("#FF3E8A")
    YELLOW = rgb("#FFD43B")

    b = PartBuilder("board", pivot=(0, 0, 0), roughness=0.25, metallic=0.35, emission=0.12)
    # Main deck
    b.add_box((0.52, 1.24, 0.085), loc=(0, 0, 0.06), color=DARK, bevel=0.04, bevel_segs=2, smooth=True)
    # Curved nose & tail
    b.add_box((0.46, 0.30, 0.08), loc=(0, 0.68, 0.14), rot=(0.45, 0, 0), color=MAGENTA, bevel=0.035, smooth=True)
    b.add_box((0.46, 0.30, 0.08), loc=(0, -0.68, 0.14), rot=(-0.45, 0, 0), color=MAGENTA, bevel=0.035, smooth=True)
    # Racing stripe on top
    b.add_box((0.18, 1.10, 0.095), loc=(0, 0, 0.066), color=YELLOW, bevel=0.01)

    glow = PartBuilder("glow", pivot=(0, 0, 0), roughness=0.1, emission=1.5)
    for sx in (-0.25, 0.25):
        glow.add_box((0.05, 1.05, 0.05), loc=(sx, 0, 0.06), color=CYAN)
    for sy in (-0.42, 0.42):
        glow.add_cylinder(0.11, 0.05, segs=12, loc=(0, sy, 0.015), color=CYAN)
    save_mbm("hoverboard.mbm", [b, glow])


def build_powerups():
    RED = rgb("#FF2E4C")
    SILVER = rgb("#E2E8F0")
    CYAN = rgb("#00E5FF")
    ORANGE = rgb("#FF7A00")
    LIME = rgb("#52FF4D")
    GOLD = rgb("#FFD43B")
    PURPLE = rgb("#B5179E")

    # U-Magnet
    m = PartBuilder("magnet", pivot=(0, 0, 0), roughness=0.25, metallic=0.55, emission=0.28)
    m.add_torus(0.30, 0.125, major_segs=16, minor_segs=10, arc=math.pi, rot=(math.pi / 2, math.pi, 0), loc=(0, 0, 0.05), color=RED)
    for sx in (-0.30, 0.30):
        m.add_cylinder(0.125, 0.22, segs=12, loc=(sx, 0, 0.16), color=RED)
        m.add_cylinder(0.128, 0.14, segs=12, loc=(sx, 0, 0.34), color=SILVER)
    save_mbm("pw_magnet.mbm", [m])

    # Jetpack
    j = PartBuilder("jetpack", pivot=(0, 0, 0), roughness=0.28, metallic=0.5, emission=0.25)
    j.add_box((0.44, 0.16, 0.46), loc=(0, 0.04, 0), color=rgb("#2B3448"), bevel=0.04, smooth=True)
    for sx in (-0.22, 0.22):
        j.add_cylinder(0.14, 0.62, segs=14, loc=(sx, -0.04, 0.0), color=CYAN)
        j.add_sphere(0.14, segs=12, rings=8, loc=(sx, -0.04, 0.31), color=ORANGE)
        j.add_cylinder(0.10, 0.16, segs=12, loc=(sx, -0.04, -0.36), radius_top=0.14, color=SILVER)
        j.add_cylinder(0.145, 0.06, segs=12, loc=(sx, -0.04, 0.05), color=GOLD)
    save_mbm("pw_jetpack.mbm", [j])

    # Super Sneakers
    s = PartBuilder("sneakers", pivot=(0, 0, 0), roughness=0.35, emission=0.26)
    s.add_box((0.30, 0.68, 0.13), loc=(0, 0, -0.14), color=rgb("#FFFFFF"), bevel=0.04, smooth=True)
    s.add_box((0.28, 0.56, 0.28), loc=(0, -0.05, 0.04), color=LIME, bevel=0.06, smooth=True)
    s.add_box((0.26, 0.26, 0.16), loc=(0, -0.18, 0.22), color=LIME, bevel=0.05, smooth=True)
    for sx in (-0.17, 0.17):
        s.add_box((0.06, 0.34, 0.16), loc=(sx, -0.16, 0.16), rot=(-0.35, 0, 0), color=GOLD, bevel=0.015)
    save_mbm("pw_sneakers.mbm", [s])

    # 2x Multiplier Badge
    x2 = PartBuilder("multiplier", pivot=(0, 0, 0), roughness=0.22, metallic=0.6, emission=0.35)
    x2.add_cylinder(0.42, 0.14, segs=8, loc=(0, 0, 0), rot=(math.pi / 2, math.pi / 8, 0), color=PURPLE)
    x2.add_cylinder(0.32, 0.165, segs=8, loc=(0, 0, 0), rot=(math.pi / 2, 0, 0), color=GOLD)
    x2.add_box((0.36, 0.20, 0.10), loc=(0, 0, 0), rot=(0, math.pi / 4, 0), color=rgb("#FFFFFF"), bevel=0.015)
    x2.add_box((0.36, 0.20, 0.10), loc=(0, 0, 0), rot=(0, -math.pi / 4, 0), color=rgb("#FFFFFF"), bevel=0.015)
    save_mbm("pw_multiplier.mbm", [x2])


# ---------------------------------------------------------------------------
# 7. ENVIRONMENT PROPS (Gantry, Lamp Post, Stylized Tree, Arch Pillar)
# ---------------------------------------------------------------------------
def build_env_props():
    STEEL = rgb("#3A4558")
    STEEL_LIGHT = rgb("#64748B")
    TRUNK = rgb("#7A4E2D")
    LEAF1 = rgb("#2ECC71")
    LEAF2 = rgb("#58D68D")
    LEAF3 = rgb("#27AE60")
    LAMP_GLOW = rgb("#FFF3B0")

    # Overhead railway signal gantry spanning all 3 tracks
    g = PartBuilder("gantry", pivot=(0, 0, 0), roughness=0.45, metallic=0.5)
    for sx in (-4.4, 4.4):
        g.add_box((0.34, 0.34, 5.75), loc=(sx, 0, 2.875), color=STEEL, bevel=0.03)
        g.add_box((0.68, 0.68, 0.36), loc=(sx, 0, 0.18), color=STEEL_LIGHT, bevel=0.04)
    g.add_box((9.2, 0.36, 0.42), loc=(0, 0, 5.55), color=STEEL_LIGHT, bevel=0.03)
    # Cross truss bars
    for bx in (-3.0, -1.5, 0.0, 1.5, 3.0):
        g.add_box((0.12, 0.40, 0.60), loc=(bx, 0, 5.45), color=STEEL)
    # Overhead signal pods above each lane!
    gl = PartBuilder("lights", pivot=(0, 0, 0), roughness=0.1, emission=1.4)
    for lx in (-2.4, 0.0, 2.4):
        g.add_box((0.52, 0.28, 0.90), loc=(lx, -0.22, 5.05), color=rgb("#1B222F"), bevel=0.03)
        gl.add_cylinder(0.11, 0.10, segs=10, loc=(lx, -0.35, 5.25), rot=(math.pi / 2, 0, 0), color=rgb("#3DF07A"))
        gl.add_cylinder(0.11, 0.10, segs=10, loc=(lx, -0.35, 4.92), rot=(math.pi / 2, 0, 0), color=rgb("#FF4D4D"))
    save_mbm("gantry.mbm", [g, gl])

    # Trackside stylized tree
    t = PartBuilder("tree", pivot=(0, 0, 0), roughness=0.75)
    t.add_cylinder(0.28, 2.2, segs=8, loc=(0, 0, 1.1), radius_top=0.18, color=TRUNK)
    t.add_sphere(1.05, segs=12, rings=8, scale=(1.0, 1.0, 0.85), loc=(0, 0, 2.75), color=LEAF3)
    t.add_sphere(0.85, segs=10, rings=7, loc=(-0.55, 0.28, 2.35), color=LEAF1)
    t.add_sphere(0.82, segs=10, rings=7, loc=(0.55, -0.25, 2.45), color=LEAF2)
    t.add_sphere(0.72, segs=10, rings=7, loc=(0.15, 0.35, 3.45), color=LEAF2)
    save_mbm("tree.mbm", [t])

    # Trackside lamp post
    lp = PartBuilder("lamp", pivot=(0, 0, 0), roughness=0.4, metallic=0.6)
    lp.add_cylinder(0.11, 4.8, segs=8, loc=(0, 0, 2.4), radius_top=0.07, color=STEEL)
    lp.add_box((0.95, 0.12, 0.10), loc=(0.45, 0, 4.72), color=STEEL_LIGHT, bevel=0.02)
    lpg = PartBuilder("glow", pivot=(0, 0, 0), roughness=0.1, emission=1.6)
    lpg.add_box((0.40, 0.22, 0.10), loc=(0.82, 0, 4.64), color=LAMP_GLOW, bevel=0.02)
    save_mbm("lamp_post.mbm", [lp, lpg])

    # Station brick arch pillar
    ap = PartBuilder("pillar", pivot=(0, 0, 0), roughness=0.78)
    ap.add_box((0.92, 0.92, 5.2), loc=(0, 0, 2.6), color=rgb("#C86D51"), bevel=0.05)
    ap.add_box((1.12, 1.12, 0.38), loc=(0, 0, 0.19), color=rgb("#E5DED3"), bevel=0.04)
    ap.add_box((1.16, 1.16, 0.36), loc=(0, 0, 5.15), color=rgb("#E5DED3"), bevel=0.04)
    save_mbm("arch_pillar.mbm", [ap])


if __name__ == "__main__":
    clear_scene()
    build_runner()
    build_guard()
    build_dog()
    build_train_car()
    build_train_ramp()
    build_barriers()
    build_coin()
    build_hoverboard()
    build_powerups()
    build_env_props()
    print("ALL MBM MODELS GENERATED SUCCESSFULLY ->", OUT_DIR)
