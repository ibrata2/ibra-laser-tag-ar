#!/usr/bin/env python3
"""يولّد تعريف الأسلحة لنسختي الأندرويد والآيفون من مصدر واحد (حتى تبقى نفس الأشكال)."""
import os
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
# كل الأسلحة نفس الضرر — الفرق بالشكل والصوت والطلقة فقط
# الأجزاء: ('b', cx,cy,cz, sx,sy,sz, color) صندوق | ('z', bx,by,bz, r, h, color[, r2]) أسطوانة على محور Z | ('s', cx,cy,cz, r, color) كرة
# الإحداثيات: +Z = اتجاه الفوهة، الأصل عند المقبض. style: 0 سهم، 1 رصاصة، 2 ليزر
WOOD, DARK_WOOD, IRON, BLACK, BRASS = 0x8B5A2B, 0x5C3A1E, 0x55585E, 0x222428, 0xB08D57
W = [
 dict(name="قوس النشاب", era=0, style=0, color=0xFFB347, muzzle=(0, .045, .34), parts=[
   ('b', 0, 0, .06, .045, .05, .42, WOOD), ('b', 0, .025, .27, .46, .028, .035, DARK_WOOD),
   ('b', 0, .03, .23, .42, .006, .006, 0xEEEEDD), ('z', 0, .045, -.02, .009, .34, 0xC8B08A),
   ('b', 0, .045, .335, .022, .022, .03, IRON), ('b', 0, -.05, -.02, .035, .09, .05, DARK_WOOD)]),
 dict(name="مسدس الفتيل", era=0, style=1, color=0xFFD27F, muzzle=(0, .025, .31), parts=[
   ('b', 0, -.05, -.03, .035, .10, .055, WOOD), ('b', 0, .01, .03, .042, .05, .11, DARK_WOOD),
   ('z', 0, .025, .06, .015, .25, BRASS), ('b', 0, .05, .0, .012, .03, .025, IRON), ('s', 0, -.1, -.04, .025, BRASS)]),
 dict(name="المسكيت", era=0, style=1, color=0xFFD27F, muzzle=(0, .025, .68), parts=[
   ('b', 0, -.01, -.02, .045, .07, .34, WOOD), ('z', 0, .025, .1, .014, .58, IRON),
   ('b', 0, .025, .3, .05, .035, .02, BRASS), ('b', 0, .025, .5, .05, .035, .02, BRASS), ('b', 0, .05, .02, .012, .03, .025, IRON)]),
 dict(name="المسدس", era=1, style=1, color=0xFFE066, muzzle=(0, .03, .17), parts=[
   ('b', 0, .03, .05, .036, .042, .19, 0x2B2D31), ('b', 0, -.03, -.01, .032, .09, .05, 0x18191C),
   ('z', 0, .03, .14, .008, .025, BLACK), ('b', 0, .055, -.03, .01, .01, .015, 0x666666)]),
 dict(name="الكلاشنكوف", era=1, style=1, color=0xFFE066, muzzle=(0, .03, .55), parts=[
   ('b', 0, .02, .08, .045, .06, .30, 0x34363B), ('b', 0, 0, -.14, .04, .065, .16, 0x8B4513),
   ('b', 0, .015, .29, .05, .048, .12, 0x8B4513), ('z', 0, .03, .35, .009, .2, BLACK),
   ('b', 0, -.07, .12, .032, .11, .05, 0x2A2A2A), ('b', 0, .06, .3, .008, .02, .01, BLACK)]),
 dict(name="بندقية الصيد", era=1, style=1, color=0xFFC04D, muzzle=(0, .035, .59), parts=[
   ('b', 0, -.005, -.12, .04, .07, .18, 0x6B3E26), ('b', 0, .02, .04, .046, .056, .16, 0x2E2E2E),
   ('z', 0, .035, .12, .015, .47, 0x3A3A3A), ('b', 0, .006, .3, .042, .036, .11, 0x5A3520)]),
 dict(name="مسدس البلازما", era=2, style=2, color=0x26D9FF, muzzle=(0, .03, .2), parts=[
   ('b', 0, .03, .05, .05, .06, .16, 0xE8ECF5), ('b', 0, -.03, -.01, .035, .09, .05, 0x2A2F45),
   ('z', 0, .03, .13, .022, .04, 0x00E5FF), ('s', 0, .03, .185, .018, 0x7DF9FF), ('b', .026, .03, .05, .004, .02, .12, 0x00E5FF)]),
 dict(name="بندقية الليزر", era=2, style=2, color=0xFF3DA6, muzzle=(0, .03, .52), parts=[
   ('b', 0, .02, .1, .05, .07, .38, 0xF0F0F5), ('b', 0, 0, -.14, .04, .07, .14, 0x2A2F45),
   ('b', .027, .02, .1, .004, .02, .3, 0xFF3DA6), ('b', -.027, .02, .1, .004, .02, .3, 0xFF3DA6),
   ('z', 0, .03, .29, .012, .21, 0x2A2F45), ('s', 0, .03, .505, .014, 0xFF7FD0), ('b', 0, -.05, .02, .035, .08, .05, 0x2A2F45)]),
 dict(name="المدفع الأيوني", era=2, style=2, color=0xB4FF3B, muzzle=(0, .03, .38), parts=[
   ('z', 0, .03, -.12, .042, .42, 0x3A3F5C), ('z', 0, .03, .04, .05, .03, 0xB4FF3B), ('z', 0, .03, .15, .05, .03, 0xB4FF3B),
   ('z', 0, .03, .3, .032, .07, 0x2A2F45, .047), ('b', 0, -.045, 0, .035, .09, .05, 0x1A1D2E), ('s', 0, .03, .37, .02, 0xE6FF9A)]),
]
ERAS = ["قديمة", "حديثة", "مستقبلية"]

def f(v): return f"{v}f"
kt = ["package com.ibraprogram.lasertag", "", "// تم توليده تلقائياً من tools/gen_weapons.py — لا تعدله يدوياً", "",
      "class Weapon(val id: Int, val name: String, val era: Int, val style: Int, val color: Int, val muzzle: V3, val build: (MeshBuilder) -> Unit)", "",
      "object Weapons {", f"    val ERAS = arrayOf({', '.join(chr(34)+e+chr(34) for e in ERAS)})", "    val ALL = listOf("]
for i, w in enumerate(W):
    calls = []
    for p in w['parts']:
        if p[0] == 'b': calls.append(f"b.box({f(p[1])}, {f(p[2])}, {f(p[3])}, {f(p[4])}, {f(p[5])}, {f(p[6])}, 0x{p[7]:06X})")
        elif p[0] == 'z':
            r2 = f", r2 = {f(p[7])}" if len(p) > 7 else ""
            calls.append(f"b.cylinder(V3({f(p[1])}, {f(p[2])}, {f(p[3])}), {f(p[4])}, {f(p[5])}, 0x{p[6]:06X}, 8, Axis.Z{r2})")
        elif p[0] == 's': calls.append(f"b.sphere(V3({f(p[1])}, {f(p[2])}, {f(p[3])}), {f(p[4])}, 0x{p[5]:06X}, 8, 5)")
    m = w['muzzle']
    kt.append(f"        Weapon({i}, \"{w['name']}\", {w['era']}, {w['style']}, 0x{w['color']:06X}, V3({f(m[0])}, {f(m[1])}, {f(m[2])})) {{ b ->")
    for c in calls: kt.append("            " + c)
    kt.append("        },")
kt += ["    )", "    fun of(id: Int): Weapon? = ALL.getOrNull(id)", "}", ""]
open(os.path.join(ROOT, "android/app/src/main/java/com/ibraprogram/lasertag/Weapons.kt"), "w").write("\n".join(kt))

def s(v): return f"{v}"
sw = ["import SceneKit", "import UIKit", "", "// تم توليده تلقائياً من tools/gen_weapons.py — لا تعدله يدوياً", "",
      "enum WPart { case box(Float, Float, Float, Float, Float, Float, Int); case cylZ(Float, Float, Float, Float, Float, Int, Float); case sphere(Float, Float, Float, Float, Int) }", "",
      "struct Weapon { let id: Int; let name: String; let era: Int; let style: Int; let color: Int; let muzzle: V3; let parts: [WPart] }", "",
      "enum Weapons {", f"    static let eras = [{', '.join(chr(34)+e+chr(34) for e in ERAS)}]", "    static let all: [Weapon] = ["]
for i, w in enumerate(W):
    parts = []
    for p in w['parts']:
        if p[0] == 'b': parts.append(f".box({p[1]}, {p[2]}, {p[3]}, {p[4]}, {p[5]}, {p[6]}, 0x{p[7]:06X})")
        elif p[0] == 'z': parts.append(f".cylZ({p[1]}, {p[2]}, {p[3]}, {p[4]}, {p[5]}, 0x{p[6]:06X}, {p[7] if len(p) > 7 else p[4]})")
        elif p[0] == 's': parts.append(f".sphere({p[1]}, {p[2]}, {p[3]}, {p[4]}, 0x{p[5]:06X})")
    m = w['muzzle']
    sw.append(f"        Weapon(id: {i}, name: \"{w['name']}\", era: {w['era']}, style: {w['style']}, color: 0x{w['color']:06X}, muzzle: V3({m[0]}, {m[1]}, {m[2]}), parts: [")
    sw.append("            " + ",\n            ".join(parts) + "]),")
sw += ["    ]", "    static func of(_ id: Int) -> Weapon? { id >= 0 && id < all.count ? all[id] : nil }", "}", ""]
open(os.path.join(ROOT, "ios/IbraLaser/Weapons.swift"), "w").write("\n".join(sw))
print("ok", len(W))
