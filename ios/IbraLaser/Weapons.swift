import SceneKit
import UIKit

// تم توليده تلقائياً من tools/gen_weapons.py — لا تعدله يدوياً

enum WPart { case box(Float, Float, Float, Float, Float, Float, Int); case cylZ(Float, Float, Float, Float, Float, Int, Float); case sphere(Float, Float, Float, Float, Int) }

struct Weapon { let id: Int; let name: String; let era: Int; let style: Int; let color: Int; let muzzle: V3; let parts: [WPart] }

enum Weapons {
    static let eras = ["قديمة", "حديثة", "مستقبلية"]
    static let all: [Weapon] = [
        Weapon(id: 0, name: "قوس النشاب", era: 0, style: 0, color: 0xFFB347, muzzle: V3(0, 0.045, 0.34), parts: [
            .box(0, 0, 0.06, 0.045, 0.05, 0.42, 0x8B5A2B),
            .box(0, 0.025, 0.27, 0.46, 0.028, 0.035, 0x5C3A1E),
            .box(0, 0.03, 0.23, 0.42, 0.006, 0.006, 0xEEEEDD),
            .cylZ(0, 0.045, -0.02, 0.009, 0.34, 0xC8B08A, 0.009),
            .box(0, 0.045, 0.335, 0.022, 0.022, 0.03, 0x55585E),
            .box(0, -0.05, -0.02, 0.035, 0.09, 0.05, 0x5C3A1E)]),
        Weapon(id: 1, name: "مسدس الفتيل", era: 0, style: 1, color: 0xFFD27F, muzzle: V3(0, 0.025, 0.31), parts: [
            .box(0, -0.05, -0.03, 0.035, 0.1, 0.055, 0x8B5A2B),
            .box(0, 0.01, 0.03, 0.042, 0.05, 0.11, 0x5C3A1E),
            .cylZ(0, 0.025, 0.06, 0.015, 0.25, 0xB08D57, 0.015),
            .box(0, 0.05, 0.0, 0.012, 0.03, 0.025, 0x55585E),
            .sphere(0, -0.1, -0.04, 0.025, 0xB08D57)]),
        Weapon(id: 2, name: "المسكيت", era: 0, style: 1, color: 0xFFD27F, muzzle: V3(0, 0.025, 0.68), parts: [
            .box(0, -0.01, -0.02, 0.045, 0.07, 0.34, 0x8B5A2B),
            .cylZ(0, 0.025, 0.1, 0.014, 0.58, 0x55585E, 0.014),
            .box(0, 0.025, 0.3, 0.05, 0.035, 0.02, 0xB08D57),
            .box(0, 0.025, 0.5, 0.05, 0.035, 0.02, 0xB08D57),
            .box(0, 0.05, 0.02, 0.012, 0.03, 0.025, 0x55585E)]),
        Weapon(id: 3, name: "المسدس", era: 1, style: 1, color: 0xFFE066, muzzle: V3(0, 0.03, 0.17), parts: [
            .box(0, 0.03, 0.05, 0.036, 0.042, 0.19, 0x2B2D31),
            .box(0, -0.03, -0.01, 0.032, 0.09, 0.05, 0x18191C),
            .cylZ(0, 0.03, 0.14, 0.008, 0.025, 0x222428, 0.008),
            .box(0, 0.055, -0.03, 0.01, 0.01, 0.015, 0x666666)]),
        Weapon(id: 4, name: "الكلاشنكوف", era: 1, style: 1, color: 0xFFE066, muzzle: V3(0, 0.03, 0.55), parts: [
            .box(0, 0.02, 0.08, 0.045, 0.06, 0.3, 0x34363B),
            .box(0, 0, -0.14, 0.04, 0.065, 0.16, 0x8B4513),
            .box(0, 0.015, 0.29, 0.05, 0.048, 0.12, 0x8B4513),
            .cylZ(0, 0.03, 0.35, 0.009, 0.2, 0x222428, 0.009),
            .box(0, -0.07, 0.12, 0.032, 0.11, 0.05, 0x2A2A2A),
            .box(0, 0.06, 0.3, 0.008, 0.02, 0.01, 0x222428)]),
        Weapon(id: 5, name: "بندقية الصيد", era: 1, style: 1, color: 0xFFC04D, muzzle: V3(0, 0.035, 0.59), parts: [
            .box(0, -0.005, -0.12, 0.04, 0.07, 0.18, 0x6B3E26),
            .box(0, 0.02, 0.04, 0.046, 0.056, 0.16, 0x2E2E2E),
            .cylZ(0, 0.035, 0.12, 0.015, 0.47, 0x3A3A3A, 0.015),
            .box(0, 0.006, 0.3, 0.042, 0.036, 0.11, 0x5A3520)]),
        Weapon(id: 6, name: "مسدس البلازما", era: 2, style: 2, color: 0x26D9FF, muzzle: V3(0, 0.03, 0.2), parts: [
            .box(0, 0.03, 0.05, 0.05, 0.06, 0.16, 0xE8ECF5),
            .box(0, -0.03, -0.01, 0.035, 0.09, 0.05, 0x2A2F45),
            .cylZ(0, 0.03, 0.13, 0.022, 0.04, 0x00E5FF, 0.022),
            .sphere(0, 0.03, 0.185, 0.018, 0x7DF9FF),
            .box(0.026, 0.03, 0.05, 0.004, 0.02, 0.12, 0x00E5FF)]),
        Weapon(id: 7, name: "بندقية الليزر", era: 2, style: 2, color: 0xFF3DA6, muzzle: V3(0, 0.03, 0.52), parts: [
            .box(0, 0.02, 0.1, 0.05, 0.07, 0.38, 0xF0F0F5),
            .box(0, 0, -0.14, 0.04, 0.07, 0.14, 0x2A2F45),
            .box(0.027, 0.02, 0.1, 0.004, 0.02, 0.3, 0xFF3DA6),
            .box(-0.027, 0.02, 0.1, 0.004, 0.02, 0.3, 0xFF3DA6),
            .cylZ(0, 0.03, 0.29, 0.012, 0.21, 0x2A2F45, 0.012),
            .sphere(0, 0.03, 0.505, 0.014, 0xFF7FD0),
            .box(0, -0.05, 0.02, 0.035, 0.08, 0.05, 0x2A2F45)]),
        Weapon(id: 8, name: "المدفع الأيوني", era: 2, style: 2, color: 0xB4FF3B, muzzle: V3(0, 0.03, 0.38), parts: [
            .cylZ(0, 0.03, -0.12, 0.042, 0.42, 0x3A3F5C, 0.042),
            .cylZ(0, 0.03, 0.04, 0.05, 0.03, 0xB4FF3B, 0.05),
            .cylZ(0, 0.03, 0.15, 0.05, 0.03, 0xB4FF3B, 0.05),
            .cylZ(0, 0.03, 0.3, 0.032, 0.07, 0x2A2F45, 0.047),
            .box(0, -0.045, 0, 0.035, 0.09, 0.05, 0x1A1D2E),
            .sphere(0, 0.03, 0.37, 0.02, 0xE6FF9A)]),
    ]
    static func of(_ id: Int) -> Weapon? { id >= 0 && id < all.count ? all[id] : nil }
}
