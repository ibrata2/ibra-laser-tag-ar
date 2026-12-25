package com.ibraprogram.lasertag

// تم توليده تلقائياً من tools/gen_weapons.py — لا تعدله يدوياً

class Weapon(val id: Int, val name: String, val era: Int, val style: Int, val color: Int, val muzzle: V3, val build: (MeshBuilder) -> Unit)

object Weapons {
    val ERAS = arrayOf("قديمة", "حديثة", "مستقبلية")
    val ALL = listOf(
        Weapon(0, "قوس النشاب", 0, 0, 0xFFB347, V3(0f, 0.045f, 0.34f)) { b ->
            b.box(0f, 0f, 0.06f, 0.045f, 0.05f, 0.42f, 0x8B5A2B)
            b.box(0f, 0.025f, 0.27f, 0.46f, 0.028f, 0.035f, 0x5C3A1E)
            b.box(0f, 0.03f, 0.23f, 0.42f, 0.006f, 0.006f, 0xEEEEDD)
            b.cylinder(V3(0f, 0.045f, -0.02f), 0.009f, 0.34f, 0xC8B08A, 8, Axis.Z)
            b.box(0f, 0.045f, 0.335f, 0.022f, 0.022f, 0.03f, 0x55585E)
            b.box(0f, -0.05f, -0.02f, 0.035f, 0.09f, 0.05f, 0x5C3A1E)
        },
        Weapon(1, "مسدس الفتيل", 0, 1, 0xFFD27F, V3(0f, 0.025f, 0.31f)) { b ->
            b.box(0f, -0.05f, -0.03f, 0.035f, 0.1f, 0.055f, 0x8B5A2B)
            b.box(0f, 0.01f, 0.03f, 0.042f, 0.05f, 0.11f, 0x5C3A1E)
            b.cylinder(V3(0f, 0.025f, 0.06f), 0.015f, 0.25f, 0xB08D57, 8, Axis.Z)
            b.box(0f, 0.05f, 0.0f, 0.012f, 0.03f, 0.025f, 0x55585E)
            b.sphere(V3(0f, -0.1f, -0.04f), 0.025f, 0xB08D57, 8, 5)
        },
        Weapon(2, "المسكيت", 0, 1, 0xFFD27F, V3(0f, 0.025f, 0.68f)) { b ->
            b.box(0f, -0.01f, -0.02f, 0.045f, 0.07f, 0.34f, 0x8B5A2B)
            b.cylinder(V3(0f, 0.025f, 0.1f), 0.014f, 0.58f, 0x55585E, 8, Axis.Z)
            b.box(0f, 0.025f, 0.3f, 0.05f, 0.035f, 0.02f, 0xB08D57)
            b.box(0f, 0.025f, 0.5f, 0.05f, 0.035f, 0.02f, 0xB08D57)
            b.box(0f, 0.05f, 0.02f, 0.012f, 0.03f, 0.025f, 0x55585E)
        },
        Weapon(3, "المسدس", 1, 1, 0xFFE066, V3(0f, 0.03f, 0.17f)) { b ->
            b.box(0f, 0.03f, 0.05f, 0.036f, 0.042f, 0.19f, 0x2B2D31)
            b.box(0f, -0.03f, -0.01f, 0.032f, 0.09f, 0.05f, 0x18191C)
            b.cylinder(V3(0f, 0.03f, 0.14f), 0.008f, 0.025f, 0x222428, 8, Axis.Z)
            b.box(0f, 0.055f, -0.03f, 0.01f, 0.01f, 0.015f, 0x666666)
        },
        Weapon(4, "الكلاشنكوف", 1, 1, 0xFFE066, V3(0f, 0.03f, 0.55f)) { b ->
            b.box(0f, 0.02f, 0.08f, 0.045f, 0.06f, 0.3f, 0x34363B)
            b.box(0f, 0f, -0.14f, 0.04f, 0.065f, 0.16f, 0x8B4513)
            b.box(0f, 0.015f, 0.29f, 0.05f, 0.048f, 0.12f, 0x8B4513)
            b.cylinder(V3(0f, 0.03f, 0.35f), 0.009f, 0.2f, 0x222428, 8, Axis.Z)
            b.box(0f, -0.07f, 0.12f, 0.032f, 0.11f, 0.05f, 0x2A2A2A)
            b.box(0f, 0.06f, 0.3f, 0.008f, 0.02f, 0.01f, 0x222428)
        },
        Weapon(5, "بندقية الصيد", 1, 1, 0xFFC04D, V3(0f, 0.035f, 0.59f)) { b ->
            b.box(0f, -0.005f, -0.12f, 0.04f, 0.07f, 0.18f, 0x6B3E26)
            b.box(0f, 0.02f, 0.04f, 0.046f, 0.056f, 0.16f, 0x2E2E2E)
            b.cylinder(V3(0f, 0.035f, 0.12f), 0.015f, 0.47f, 0x3A3A3A, 8, Axis.Z)
            b.box(0f, 0.006f, 0.3f, 0.042f, 0.036f, 0.11f, 0x5A3520)
        },
        Weapon(6, "مسدس البلازما", 2, 2, 0x26D9FF, V3(0f, 0.03f, 0.2f)) { b ->
            b.box(0f, 0.03f, 0.05f, 0.05f, 0.06f, 0.16f, 0xE8ECF5)
            b.box(0f, -0.03f, -0.01f, 0.035f, 0.09f, 0.05f, 0x2A2F45)
            b.cylinder(V3(0f, 0.03f, 0.13f), 0.022f, 0.04f, 0x00E5FF, 8, Axis.Z)
            b.sphere(V3(0f, 0.03f, 0.185f), 0.018f, 0x7DF9FF, 8, 5)
            b.box(0.026f, 0.03f, 0.05f, 0.004f, 0.02f, 0.12f, 0x00E5FF)
        },
        Weapon(7, "بندقية الليزر", 2, 2, 0xFF3DA6, V3(0f, 0.03f, 0.52f)) { b ->
            b.box(0f, 0.02f, 0.1f, 0.05f, 0.07f, 0.38f, 0xF0F0F5)
            b.box(0f, 0f, -0.14f, 0.04f, 0.07f, 0.14f, 0x2A2F45)
            b.box(0.027f, 0.02f, 0.1f, 0.004f, 0.02f, 0.3f, 0xFF3DA6)
            b.box(-0.027f, 0.02f, 0.1f, 0.004f, 0.02f, 0.3f, 0xFF3DA6)
            b.cylinder(V3(0f, 0.03f, 0.29f), 0.012f, 0.21f, 0x2A2F45, 8, Axis.Z)
            b.sphere(V3(0f, 0.03f, 0.505f), 0.014f, 0xFF7FD0, 8, 5)
            b.box(0f, -0.05f, 0.02f, 0.035f, 0.08f, 0.05f, 0x2A2F45)
        },
        Weapon(8, "المدفع الأيوني", 2, 2, 0xB4FF3B, V3(0f, 0.03f, 0.38f)) { b ->
            b.cylinder(V3(0f, 0.03f, -0.12f), 0.042f, 0.42f, 0x3A3F5C, 8, Axis.Z)
            b.cylinder(V3(0f, 0.03f, 0.04f), 0.05f, 0.03f, 0xB4FF3B, 8, Axis.Z)
            b.cylinder(V3(0f, 0.03f, 0.15f), 0.05f, 0.03f, 0xB4FF3B, 8, Axis.Z)
            b.cylinder(V3(0f, 0.03f, 0.3f), 0.032f, 0.07f, 0x2A2F45, 8, Axis.Z, r2 = 0.047f)
            b.box(0f, -0.045f, 0f, 0.035f, 0.09f, 0.05f, 0x1A1D2E)
            b.sphere(V3(0f, 0.03f, 0.37f), 0.02f, 0xE6FF9A, 8, 5)
        },
    )
    fun of(id: Int): Weapon? = ALL.getOrNull(id)
}
