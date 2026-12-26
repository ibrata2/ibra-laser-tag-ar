import ARKit
import SceneKit
import UIKit

/// ليزر IBRA — IBRA LASER TAG AR (نسخة الآيفون). برمجة وتطوير ابراهيم الخزرجي
final class GameViewController: UIViewController, ARSCNViewDelegate, ARSessionDelegate, UITextFieldDelegate {

    static let gold = UIColor(red: 0.83, green: 0.69, blue: 0.22, alpha: 1)
    static let panel = UIColor(red: 0.055, green: 0.063, blue: 0.14, alpha: 0.9)
    static let panel2 = UIColor(red: 0.12, green: 0.145, blue: 0.28, alpha: 1)
    static let cyan = UIColor(red: 0.15, green: 0.85, blue: 1, alpha: 1)
    static let magenta = UIColor(red: 1, green: 0.24, blue: 0.65, alpha: 1)
    static let lime = UIColor(red: 0.71, green: 1, blue: 0.23, alpha: 1)
    static let yellow = UIColor(red: 1, green: 0.82, blue: 0.2, alpha: 1)
    static let red = UIColor(red: 1, green: 0.25, blue: 0.3, alpha: 1)
    static let ink = UIColor(red: 0.04, green: 0.05, blue: 0.14, alpha: 1)
    static let site = "https://ibraprogram.netlify.app/", telegram = "https://t.me/ibraprogram", tiktok = "https://www.tiktok.com/@ibraprogram"

    private let sceneView = ARSCNView()
    private let sfx = Sfx()
    private var game: Game?
    private var connecting = false
    private let myId = String(UUID().uuidString.replacingOccurrences(of: "-", with: "").prefix(10)).lowercased()
    private var link: CADisplayLink?
    private var lastTime = CACurrentMediaTime()

    // ——— التثبيت ———
    private enum Mode { case marker, manual }
    private var mode = Mode.marker
    private var manualPlaced = false, yawOffset: Float = 0, baseYaw: Float = 0
    private var stableFrames = 0, markerProgress: Float = 0
    private var reticleValid = false, reticlePos = V3(), reticleYaw: Float = 0
    private var sharedAnchorId: UUID?
    private var hasFloor = false, floorY: Float?
    private var trackingHint: String?
    private var tracking = false

    // ——— المشهد ———
    private var avatars: [String: AvatarNode] = [:]
    private let reticle = SCNNode()
    private var planeNodes: [UUID: SCNNode] = [:]
    private let planeLock = NSLock()
    private var planesVisible = true

    // ——— الواجهة ———
    private let menu = UIView(), connectingView = UIView(), anchoring = PassView(), lobby = PassView(), hud = PassView(), ended = UIView(), about = UIView()
    private let labelsLayer = PassView(), toastStack = UIStackView(), hurtView = UIView(), deathView = UIView()
    private var labelViews: [String: NameTag] = [:]
    private let crosshair = Crosshair()
    private let nameField = UITextField(), codeField = UITextField()
    private let anchorCode = UILabel(), anchorTitle = UILabel(), anchorHint = UILabel(), anchorWarn = UILabel()
    private var modeMarker = UIButton(), modeManual = UIButton(), placeBtn = UIButton(), confirmBtn = UIButton(), redoBtn = UIButton()
    private let markerBar = UIProgressView(progressViewStyle: .bar), yawSlider = UISlider()
    private let lobbyTitle = UILabel(), lobbyList = UIStackView(), lobbyWait = UILabel()
    private var startBtn = UIButton()
    private let hpBar = UIProgressView(progressViewStyle: .bar), hpText = UILabel(), scoreText = UILabel(), timerText = UILabel(), roomSmall = UILabel()
    private let ammoText = UILabel(), reloadBar = UIProgressView(progressViewStyle: .bar), countdown = UILabel(), practice = UILabel(), deathSub = UILabel()
    private var fireBtn = UIButton()
    private let minimap = MiniMap()
    private let winner = UILabel(), scoreTable = UIStackView(), endWait = UILabel()
    private var againBtn = UIButton(), backLobbyBtn = UIButton()
    private let fatal = UILabel()
    private var lastHurt = 0, lastHit = 0, uiTick = 0

    // ——— جديد: السلاح بيدك، الأغراض، المتجر، المودات ———
    private let fpHolder = SCNNode()
    private var fpWeaponId = -2, recoil: Float = 0, lastShotSeq = 0
    private var itemNodes: [Int: SCNNode] = [:]
    private var shopNode: SCNNode?
    private let shopTag = NameTag()
    private let picker = UIView(), shopPanel = UIStackView()
    private var weaponBtns: [UIButton] = []
    private let weaponName = UILabel(), walletText = UILabel(), lobbyInfo = UILabel(), botText = UILabel()
    private var modeFfa = UIButton(), modeTeams = UIButton(), wOwn = UIButton(), wFloor = UIButton()
    private var matchRow = UIStackView(), weaponRow = UIStackView(), botRow = UIStackView()
    private var shopBtn = UIButton(), teamBtn = UIButton()
    private var enemyZ = UIButton(), enemyP = UIButton(), enemyRow = UIStackView()
    private var chosenWeapon: Int {
        get { UserDefaults.standard.object(forKey: "ibra_weapon") as? Int ?? 4 }
        set { UserDefaults.standard.set(newValue, forKey: "ibra_weapon") }
    }

    override var prefersStatusBarHidden: Bool { true }
    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .landscape }
    override var preferredInterfaceOrientationForPresentation: UIInterfaceOrientation { .landscapeRight }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        sceneView.frame = view.bounds
        sceneView.autoresizingMask = [.flexibleWidth, .flexibleHeight]
        sceneView.delegate = self
        sceneView.session.delegate = self
        sceneView.automaticallyUpdatesLighting = true
        sceneView.autoenablesDefaultLighting = true
        sceneView.antialiasingMode = .none
        sceneView.preferredFramesPerSecond = 60
        view.addSubview(sceneView)
        buildReticle()
        buildUI()
        minimap.game = { [weak self] in self?.game }
    }

    override func viewWillAppear(_ animated: Bool) {
        super.viewWillAppear(animated)
        UIApplication.shared.isIdleTimerDisabled = true
        guard ARWorldTrackingConfiguration.isSupported else { showFatal("هذا الجهاز ما يدعم الواقع المعزز (ARKit)"); return }
        runSession(images: false)
        link = CADisplayLink(target: self, selector: #selector(tick))
        link?.add(to: .main, forMode: .common)
    }

    override func viewWillDisappear(_ animated: Bool) {
        super.viewWillDisappear(animated)
        link?.invalidate(); link = nil
        sceneView.session.pause()
    }

    private var imagesEnabled = false
    private func runSession(images: Bool) {
        let c = ARWorldTrackingConfiguration()
        c.planeDetection = [.horizontal, .vertical]
        c.isLightEstimationEnabled = true
        if images, let img = UIImage(named: "ibra_marker.png") ?? UIImage(contentsOfFile: Bundle.main.path(forResource: "ibra_marker", ofType: "png") ?? ""), let cg = img.cgImage {
            let ref = ARReferenceImage(cg, orientation: .up, physicalWidth: 0.2)
            ref.name = "IBRA_MARKER"
            c.detectionImages = [ref]
            c.maximumNumberOfTrackedImages = 1
        }
        imagesEnabled = images
        sceneView.session.run(c, options: imagesEnabled ? [] : [])
    }

    private func showFatal(_ s: String) { fatal.text = s; fatal.isHidden = false }

    // ———————————————————————————— الحلقة الرئيسية

    @objc private func tick() {
        let now = CACurrentMediaTime()
        let dt = Float(min(max(now - lastTime, 0.001), 0.1)); lastTime = now
        guard let frame = sceneView.session.currentFrame else { return }
        let g = game

        switch frame.camera.trackingState {
        case .normal: tracking = true; trackingHint = nil
        case .notAvailable: tracking = false; trackingHint = "الكاميرا غير متاحة"
        case .limited(let r):
            tracking = false
            switch r {
            case .insufficientFeatures: trackingHint = "وجّه الكاميرا على أرضية أو أثاث فيه تفاصيل"
            case .excessiveMotion: trackingHint = "حرّك الموبايل أبطأ"
            case .relocalizing: trackingHint = "جارِ إعادة التتبع..."
            default: trackingHint = "حرّك الموبايل ببطء حتى يتعرف على المكان"
            }
        }

        // الأرضية
        floorY = nil
        for a in frame.anchors {
            guard let p = a as? ARPlaneAnchor, p.alignment == .horizontal, p.extent.x * p.extent.z > 0.15 else { continue }
            let y = (p.transform * simd_float4(p.center, 1)).y
            if floorY == nil || y < floorY! { floorY = y }
        }
        hasFloor = floorY != nil

        // الفضاء المشترك
        if let id = sharedAnchorId, let a = frame.anchors.first(where: { $0.identifier == id }) {
            let t = a.transform
            // الإزاحة بالجويستك = نحرك نقطة الأصل بعكس اتجاه الحركة
            let yaw = yawOf(V3(t.columns.2.x, 0, t.columns.2.z))
            let off = g?.moveOffset ?? V3()
            g?.frame = SharedFrame(origin: V3(t.columns.3.x, t.columns.3.y, t.columns.3.z) - rotY(off, yaw), yaw: yaw)
        }

        let pov = sceneView.pointOfView
        let camPos = pov.map { V3($0.simdWorldPosition.x, $0.simdWorldPosition.y, $0.simdWorldPosition.z) } ?? V3()
        let fwdS = pov?.simdWorldFront ?? simd_float3(0, 0, -1)
        let fwd = V3(fwdS.x, fwdS.y, fwdS.z)
        let camYaw = yawOf(V3(fwd.x, 0, fwd.z))

        let needAnchor = g != nil && g!.inRoom && g!.frame == nil
        setPlanesVisible(needAnchor)
        if needAnchor && mode == .marker && !imagesEnabled { runSession(images: true) }
        if needAnchor && tracking { updateAnchorFlow(frame, camPos: camPos, camYaw: camYaw) } else if !needAnchor { reticle.isHidden = true }

        g?.camWorld = camPos
        if let g = g, let f = g.frame {
            g.applyMovement(dt, camYawShared: camYaw - f.yaw)
            g.myShared = f.toShared(camPos)
            g.mySharedYaw = camYaw - f.yaw
        }
        g?.tick()
        updateFP(dt: dt)
        updateItemsAndShop(camPos: camPos, fwd: fwd)

        if let g = g {
            for s in g.shots { spawnLaser(s) }
            g.shots.removeAll()
            for k in g.sounds { sfx.play(k) }
            g.sounds.removeAll()
            for (t, c) in g.toasts { toast(t, c) }
            g.toasts.removeAll()
            if g.hurtSeq != lastHurt { lastHurt = g.hurtSeq; flashHurt(); haptic(heavy: !g.alive) }
            if g.hitSeq != lastHit { lastHit = g.hitSeq; crosshair.hit(kill: g.hitKill) }
        }
        updateAvatars(dt: dt, camPos: camPos, fwd: fwd)

        uiTick += 1
        if uiTick % 4 == 0 { refreshUI() }
    }

    // ———————————————————————————— التثبيت

    private func updateAnchorFlow(_ frame: ARFrame, camPos: V3, camYaw: Float) {
        if mode == .marker {
            let img = frame.anchors.compactMap { $0 as? ARImageAnchor }.first { $0.isTracked }
            guard let im = img else {
                stableFrames = max(0, stableFrames - 2); markerProgress = Float(stableFrames) / 25
                reticleValid = false; reticle.isHidden = true; return
            }
            let t = im.transform
            let up = V3(t.columns.1.x, t.columns.1.y, t.columns.1.z)
            var pos = V3(t.columns.3.x, t.columns.3.y, t.columns.3.z)
            let fwdDir: V3
            if abs(up.y) > 0.7 {
                fwdDir = V3(-t.columns.2.x, 0, -t.columns.2.z)          // أعلى العلامة = الأمام
            } else {
                fwdDir = V3(up.x, 0, up.z)                               // علامة على الجدار
                pos = V3(pos.x, floorY ?? (camPos.y - 1.4), pos.z)
            }
            setReticle(pos, yawOf(fwdDir))
            stableFrames += 1
            markerProgress = clamp01(Float(stableFrames) / 25)
            if stableFrames >= 25 { confirmAnchor() }
            return
        }
        if !manualPlaced {
            reticleValid = false
            let c = CGPoint(x: sceneView.bounds.midX, y: sceneView.bounds.midY)
            if let q = sceneView.raycastQuery(from: c, allowing: .existingPlaneGeometry, alignment: .horizontal),
               let hit = sceneView.session.raycast(q).first {
                baseYaw = camYaw
                let p = hit.worldTransform.columns.3
                setReticle(V3(p.x, p.y, p.z), baseYaw)
            } else { reticle.isHidden = true }
        } else {
            setReticle(reticlePos, baseYaw + yawOffset)
        }
    }

    private func setReticle(_ p: V3, _ yaw: Float) {
        reticlePos = p; reticleYaw = yaw; reticleValid = true
        reticle.isHidden = false
        reticle.simdPosition = simd_float3(p.x, p.y + 0.005, p.z)
        reticle.eulerAngles = SCNVector3(0, yaw * .pi / 180, 0)
    }

    private func resetFlow() {
        manualPlaced = false; yawOffset = 0; stableFrames = 0; markerProgress = 0; reticleValid = false
        reticle.isHidden = true; yawSlider.value = 0
    }

    private func confirmAnchor() {
        guard reticleValid else { return }
        let r = reticleYaw * .pi / 180, c = cosf(r), s = sinf(r)
        let m = simd_float4x4(columns: (simd_float4(c, 0, -s, 0), simd_float4(0, 1, 0, 0), simd_float4(s, 0, c, 0),
                                        simd_float4(reticlePos.x, reticlePos.y, reticlePos.z, 1)))
        let a = ARAnchor(name: "ibra_shared", transform: m)
        if let old = sharedAnchorId, let oa = sceneView.session.currentFrame?.anchors.first(where: { $0.identifier == old }) { sceneView.session.remove(anchor: oa) }
        sceneView.session.add(anchor: a)
        sharedAnchorId = a.identifier
        game?.frame = SharedFrame(origin: reticlePos, yaw: reticleYaw)
        resetFlow()
        sfx.play(.anchor); haptic(heavy: false)
    }

    private func reanchor() {
        if let old = sharedAnchorId, let oa = sceneView.session.currentFrame?.anchors.first(where: { $0.identifier == old }) { sceneView.session.remove(anchor: oa) }
        sharedAnchorId = nil
        game?.frame = nil
        resetFlow()
    }

    private func buildReticle() {
        let ring = SCNNode(geometry: glowTorus(0.25, 0.01, GameViewController.cyan))
        reticle.addChildNode(ring)
        func bar(_ len: Float, _ x: Float, _ z: Float, _ yaw: Float) {
            let b = SCNBox(width: 0.03, height: 0.004, length: CGFloat(len), chamferRadius: 0)
            b.firstMaterial = glowMaterial(GameViewController.yellow)
            let n = SCNNode(geometry: b); n.position = SCNVector3(x, 0, z); n.eulerAngles.y = yaw
            reticle.addChildNode(n)
        }
        bar(0.6, 0, 0.15, 0)
        bar(0.18, -0.055, 0.38, -0.7)
        bar(0.18, 0.055, 0.38, 0.7)
        reticle.isHidden = true
        sceneView.scene.rootNode.addChildNode(reticle)
    }

    // ———————————————————————————— الأرضيات

    func renderer(_ renderer: SCNSceneRenderer, nodeFor anchor: ARAnchor) -> SCNNode? {
        guard let p = anchor as? ARPlaneAnchor, let dev = sceneView.device, let geo = ARSCNPlaneGeometry(device: dev) else { return nil }
        geo.update(from: p.geometry)
        let m = SCNMaterial(); m.diffuse.contents = GameViewController.cyan.withAlphaComponent(0.25); m.lightingModel = .constant
        m.isDoubleSided = true; m.writesToDepthBuffer = false
        geo.materials = [m]
        let n = SCNNode(geometry: geo)
        planeLock.lock(); planeNodes[anchor.identifier] = n; n.isHidden = !planesVisible; planeLock.unlock()
        return n
    }

    func renderer(_ renderer: SCNSceneRenderer, didUpdate node: SCNNode, for anchor: ARAnchor) {
        if let p = anchor as? ARPlaneAnchor, let geo = node.geometry as? ARSCNPlaneGeometry { geo.update(from: p.geometry) }
    }

    func renderer(_ renderer: SCNSceneRenderer, didRemove node: SCNNode, for anchor: ARAnchor) {
        planeLock.lock(); planeNodes.removeValue(forKey: anchor.identifier); planeLock.unlock()
    }

    private func setPlanesVisible(_ v: Bool) {
        if v == planesVisible { return }
        planesVisible = v
        planeLock.lock(); for n in planeNodes.values { n.isHidden = !v }; planeLock.unlock()
    }

    // ———————————————————————————— الروبوتات

    private func updateAvatars(dt: Float, camPos: V3, fwd: V3) {
        guard let g = game, let f = g.frame else {
            for (_, a) in avatars { a.removeAll() }; avatars.removeAll()
            for (_, l) in labelViews { l.removeFromSuperview() }; labelViews.removeAll()
            return
        }
        let k = 1 - expf(-14 * dt)
        let t = Float(CACurrentMediaTime())
        for (id, p) in g.players {
            let av: AvatarNode
            if let existing = avatars[id] { av = existing } else {
                av = AvatarNode(color: g.colorOf(p), model: p.model, zombie: p.zombie)
                sceneView.scene.rootNode.addChildNode(av.root); sceneView.scene.rootNode.addChildNode(av.ring)
                avatars[id] = av
            }
            av.setColor(g.colorOf(p)); av.setWeapon(p.weapon)
            guard p.anchored else { av.root.isHidden = true; av.ring.isHidden = true; p.hasPose = false; labelViews[id]?.isHidden = true; continue }
            let tw = f.fromShared(p.shared), ty = p.sharedYaw + f.yaw
            if !p.hasPose { p.world = tw; p.worldYaw = ty; p.hasPose = true }
            p.world = V3.lerp(p.world, tw, k); p.worldYaw = lerpAngle(p.worldYaw, ty, k)
            p.flash = max(0, p.flash - dt * 5)
            let blink = p.protectedNow && Int(t * 8) % 2 == 0
            let now = CACurrentMediaTime()
            if !p.alive { if p.deadSince == 0 { p.deadSince = now } } else { p.deadSince = 0 }
            let moved = (p.world - p.prevWorld).len / max(dt, 0.001)
            p.moveAmt += (clamp01(moved / 0.5) - p.moveAmt) * 0.15
            p.prevWorld = p.world
            if av.isCharacter {
                av.root.isHidden = blink || (!p.alive && now - p.deadSince > 1.6)
                av.root.simdPosition = simd_float3(p.world.x, p.world.y, p.world.z)
                av.animate(t: t, walk: p.moveAmt, seed: Float(p.color), floorOffset: f.origin.y - p.world.y,
                           fall: p.deadSince > 0 ? Float(min(1, (now - p.deadSince) / 0.45)) : 0,
                           sink: p.deadSince > 0 ? Float(min(1, max(0, (now - p.deadSince - 0.9) / 0.7))) * 0.5 : 0)
            } else {
                av.root.isHidden = !p.alive || blink
                av.root.simdPosition = simd_float3(p.world.x, p.world.y + sinf(t * 3 + Float(p.color)) * 0.015, p.world.z)
            }
            av.root.eulerAngles = SCNVector3(0, p.worldYaw * .pi / 180, 0)
            av.setFlash(p.flash)
            av.ring.isHidden = false
            av.ring.simdPosition = simd_float3(p.world.x, f.origin.y + 0.01, p.world.z)
            av.ring.opacity = p.alive ? 0.9 : 0.35

            // الاسم + الصحة
            let tag: NameTag
            if let existing = labelViews[id] { tag = existing } else { tag = NameTag(); labelsLayer.addSubview(tag); labelViews[id] = tag }
            let head = p.world + V3(0, p.model >= 0 ? 0.32 : 0.5, 0)
            let rel = head - camPos
            if rel.dot(fwd) > 0.1 {
                let sp = sceneView.projectPoint(SCNVector3(head.x, head.y, head.z))
                let scale = CGFloat(min(max(2.5 / max(rel.len, 0.6), 0.55), 1.3))
                tag.isHidden = false
                tag.update(name: p.alive ? p.name : "\(p.name) (\(p.respawnLeft))", color: p.alive ? g.colorOf(p) : .lightGray,
                           hp: Float(p.hp) / Float(Rules.maxHP))
                tag.transform = CGAffineTransform(scaleX: scale, y: scale)
                tag.center = CGPoint(x: CGFloat(sp.x), y: CGFloat(sp.y))
            } else { tag.isHidden = true }
        }
        for id in avatars.keys where g.players[id] == nil {
            avatars[id]?.removeAll(); avatars.removeValue(forKey: id)
            labelViews[id]?.removeFromSuperview(); labelViews.removeValue(forKey: id)
        }
    }

    // ———————————————————————————— السلاح بيدك + الأغراض + المتجر

    private func updateFP(dt: Float) {
        guard let pov = sceneView.pointOfView else { return }
        if fpHolder.parent !== pov { pov.addChildNode(fpHolder) }
        let g = game
        let show = g != nil && g!.anchored && g!.alive && g!.phase != .ended && g!.weapon >= 0
        fpHolder.isHidden = !show
        guard let gm = g, show else { return }
        if gm.weapon != fpWeaponId, let w = Weapons.of(gm.weapon) {
            fpWeaponId = gm.weapon
            fpHolder.childNodes.forEach { $0.removeFromParentNode() }
            let n = weaponNode(w)
            n.eulerAngles = SCNVector3(0, Float.pi, 0)
            n.scale = SCNVector3(0.5, 0.5, 0.5)
            overlay(n)
            fpHolder.addChildNode(n)
        }
        if gm.shotSeq != lastShotSeq { lastShotSeq = gm.shotSeq; recoil = 1 }
        recoil = max(0, recoil - dt * 7)
        let dip: Float = gm.reloading ? 0.06 : 0
        fpHolder.position = SCNVector3(0.09, -0.13 - dip, -0.42 + recoil * 0.04)
        fpHolder.eulerAngles = SCNVector3((recoil * 9 + (gm.reloading ? -25 : 0)) * Float.pi / 180, 0, 0)
    }

    /// يخلي السلاح ينرسم فوك كل شي (ما يدخل بالحيطان أو الأجسام).
    private func overlay(_ n: SCNNode) {
        n.enumerateHierarchy { c, _ in
            c.renderingOrder = 1000
            c.geometry?.materials.forEach { $0.readsFromDepthBuffer = false; $0.writesToDepthBuffer = false }
        }
    }

    private func updateItemsAndShop(camPos: V3, fwd: V3) {
        guard let g = game, let f = g.frame else {
            itemNodes.values.forEach { $0.removeFromParentNode() }; itemNodes.removeAll()
            shopNode?.removeFromParentNode(); shopNode = nil; shopTag.isHidden = true
            return
        }
        let t = Float(CACurrentMediaTime())
        for (id, it) in g.items {
            let node: SCNNode
            if let e = itemNodes[id] { node = e } else {
                node = makeItemNode(it, floorY: f.origin.y)
                sceneView.scene.rootNode.addChildNode(node)
                itemNodes[id] = node
            }
            let w = f.fromShared(V3(it.x, 0, it.z))
            node.simdPosition = simd_float3(w.x, f.origin.y, w.z)
            if let model = node.childNode(withName: "model", recursively: false) {
                model.position.y = 0.28 + sinf(t * 2.5 + Float(id)) * 0.03
                model.eulerAngles.y = t * 1.6
            }
        }
        for id in itemNodes.keys where g.items[id] == nil { itemNodes[id]?.removeFromParentNode(); itemNodes.removeValue(forKey: id) }

        if let sh = g.shop {
            if shopNode == nil { let n = makeShopNode(); sceneView.scene.rootNode.addChildNode(n); shopNode = n }
            let w = f.fromShared(sh)
            shopNode?.simdPosition = simd_float3(w.x, w.y, w.z)
            shopNode?.eulerAngles = SCNVector3(0, (g.shopYaw + f.yaw) * .pi / 180, 0)
            if shopTag.superview == nil { labelsLayer.addSubview(shopTag) }
            let head = w + V3(0, 0.45, 0), rel = head - camPos
            if rel.dot(fwd) > 0.1 {
                let sp = sceneView.projectPoint(SCNVector3(head.x, head.y, head.z))
                shopTag.isHidden = false
                shopTag.update(name: "متجر الحايط", color: GameViewController.yellow, hp: -1)
                let scale = CGFloat(min(max(2.5 / max(rel.len, 0.6), 0.55), 1.3))
                shopTag.transform = CGAffineTransform(scaleX: scale, y: scale)
                shopTag.center = CGPoint(x: CGFloat(sp.x), y: CGFloat(sp.y))
            } else { shopTag.isHidden = true }
        } else { shopNode?.removeFromParentNode(); shopNode = nil; shopTag.isHidden = true }
    }

    private func makeItemNode(_ it: Item, floorY: Float) -> SCNNode {
        let root = SCNNode()
        let model: SCNNode
        let ringColor: UIColor
        switch it.type {
        case 0:
            model = SCNNode()
            boxPart(model, 0, 0, 0, 0.22, 0.14, 0.14, 0x4A5530)
            boxPart(model, 0, 0, 0, 0.225, 0.03, 0.145, 0xFFD233)
            ringColor = GameViewController.yellow
        case 1:
            model = SCNNode()
            boxPart(model, 0, 0, 0, 0.2, 0.16, 0.14, 0xF5F5F5)
            boxPart(model, 0, 0, 0.072, 0.12, 0.035, 0.01, 0xFF404C); boxPart(model, 0, 0, 0.072, 0.035, 0.12, 0.01, 0xFF404C)
            boxPart(model, 0, 0, -0.072, 0.12, 0.035, 0.01, 0xFF404C); boxPart(model, 0, 0, -0.072, 0.035, 0.12, 0.01, 0xFF404C)
            ringColor = GameViewController.lime
        default:
            model = Weapons.of(it.weapon).map { weaponNode($0) } ?? SCNNode()
            model.scale = SCNVector3(1.3, 1.3, 1.3)
            ringColor = GameViewController.cyan
        }
        model.name = "model"
        root.addChildNode(model)
        let ring = SCNNode(geometry: glowTorus(0.22, 0.01, ringColor)); ring.position = SCNVector3(0, 0.012, 0)
        root.addChildNode(ring)
        let beam = SCNCylinder(radius: 0.03, height: 0.6); beam.radialSegmentCount = 8
        beam.firstMaterial = glowMaterial(ringColor.withAlphaComponent(0.25))
        let bn = SCNNode(geometry: beam); bn.position = SCNVector3(0, 0.3, 0)
        root.addChildNode(bn)
        return root
    }

    private func makeShopNode() -> SCNNode {
        let n = SCNNode()
        boxPart(n, 0, 0, 0, 0.7, 0.5, 0.08, 0x1E2140)
        let screen = SCNBox(width: 0.62, height: 0.4, length: 0.01, chamferRadius: 0)
        screen.firstMaterial = glowMaterial(GameViewController.cyan.withAlphaComponent(0.6))
        let sn = SCNNode(geometry: screen); sn.position = SCNVector3(0, 0, 0.045); n.addChildNode(sn)
        boxPart(n, 0, 0.3, 0.02, 0.72, 0.1, 0.1, 0xFFD233)
        boxPart(n, -0.18, -0.02, 0.06, 0.12, 0.08, 0.05, 0x4A5530)
        boxPart(n, 0, -0.02, 0.06, 0.12, 0.1, 0.05, 0x2E9BFF)
        boxPart(n, 0.18, -0.02, 0.06, 0.1, 0.1, 0.05, 0xF5F5F5)
        return n
    }

    // ———————————————————————————— الرمي

    private func fire() {
        guard let g = game, g.frame != nil, g.phase != .ended, g.tryFire(), let pov = sceneView.pointOfView else { return }
        let cp = pov.simdWorldPosition, f = pov.simdWorldFront
        let ray = Ray(o: V3(cp.x, cp.y, cp.z), d: V3(f.x, f.y, f.z).norm)
        var best = Rules.range
        var target: RemotePlayer?
        for p in g.players.values where p.hasPose && p.alive && p.anchored {
            let floorY = g.frame?.origin.y ?? (p.world.y - 1.5)
            let th = ray.hitSphere(p.world, p.model >= 0 ? 0.2 : 0.26)
            let tb = p.model >= 0 ? ray.hitCapsule(p.world + V3(0, -0.25, 0), V3(p.world.x, floorY + 0.3, p.world.z), 0.3)
                                  : ray.hitCapsule(p.world + V3(0, -0.42, 0), p.world + V3(0, -0.98, 0), 0.33)
            guard let tt = [th, tb].compactMap({ $0 }).min() else { continue }
            if tt < best { best = tt; target = p }
        }
        let mz = Weapons.of(g.weapon)?.muzzle ?? V3(0, 0, 0.3)
        let gun = fpHolder.childNodes.first ?? fpHolder
        let m = gun.simdConvertPosition(simd_float3(mz.x, mz.y, mz.z), to: nil)
        g.afterShot(from: V3(m.x, m.y, m.z), to: ray.at(best), target: target)
    }

    private func spawnLaser(_ s: LaserShot) {
        let from = simd_float3(s.from.x, s.from.y, s.from.z), to = simd_float3(s.to.x, s.to.y, s.to.z)
        let len = simd_length(to - from)
        guard len > 0.01 else { return }
        if s.style != 2 {
            // سهم أو رصاصة تطير من الفوهة للهدف
            let seg: Float = s.style == 0 ? 0.35 : 0.5
            let cyl = SCNCylinder(radius: s.style == 0 ? 0.012 : 0.006, height: CGFloat(seg)); cyl.radialSegmentCount = 6
            cyl.firstMaterial = glowMaterial(s.color)
            let bolt = SCNNode(); let piece = SCNNode(geometry: cyl); piece.position = SCNVector3(0, -seg / 2, 0); bolt.addChildNode(piece)
            bolt.simdPosition = from
            bolt.simdLook(at: to, up: simd_float3(0, 1, 0), localFront: simd_float3(0, 1, 0))
            sceneView.scene.rootNode.addChildNode(bolt)
            let dur = s.style == 0 ? 0.22 : 0.09
            bolt.runAction(.sequence([.move(to: SCNVector3(to.x, to.y, to.z), duration: dur), .removeFromParentNode()]))
            sparks(at: from, color: UIColor(red: 1, green: 0.9, blue: 0.6, alpha: 1), count: 10, speed: 0.9)
            let hitColor = s.color
            DispatchQueue.main.asyncAfter(deadline: .now() + dur) { [weak self] in
                self?.sparks(at: to, color: hitColor, count: s.hit ? 30 : 10, speed: s.hit ? 2.4 : 1.4)
            }
            return
        }
        let holder = SCNNode()
        holder.simdPosition = from
        holder.simdLook(at: to, up: simd_float3(0, 1, 0), localFront: simd_float3(0, 1, 0))
        for (r, c) in [(0.012, s.color.withAlphaComponent(0.55)), (0.004, UIColor.white)] {
            let cyl = SCNCylinder(radius: CGFloat(r), height: CGFloat(len)); cyl.radialSegmentCount = 6
            cyl.firstMaterial = glowMaterial(c)
            let n = SCNNode(geometry: cyl); n.position = SCNVector3(0, len / 2, 0)
            holder.addChildNode(n)
        }
        sceneView.scene.rootNode.addChildNode(holder)
        holder.runAction(.sequence([.fadeOut(duration: 0.16), .removeFromParentNode()]))
        sparks(at: from, color: s.color, count: 6, speed: 0.8)
        sparks(at: to, color: s.color, count: s.hit ? 30 : 10, speed: s.hit ? 2.4 : 1.4)
    }

    private static let sparkImage: UIImage = {
        let sz = CGSize(width: 32, height: 32)
        return UIGraphicsImageRenderer(size: sz).image { ctx in
            let colors = [UIColor.white.cgColor, UIColor.white.withAlphaComponent(0).cgColor] as CFArray
            let grad = CGGradient(colorsSpace: CGColorSpaceCreateDeviceRGB(), colors: colors, locations: [0, 1])!
            ctx.cgContext.drawRadialGradient(grad, startCenter: CGPoint(x: 16, y: 16), startRadius: 0, endCenter: CGPoint(x: 16, y: 16), endRadius: 16, options: [])
        }
    }()

    private func sparks(at p: simd_float3, color: UIColor, count: Int, speed: CGFloat) {
        let ps = SCNParticleSystem()
        ps.particleImage = GameViewController.sparkImage
        ps.loops = false
        ps.emissionDuration = 0.03
        ps.birthRate = CGFloat(count) / 0.03
        ps.particleLifeSpan = 0.25; ps.particleLifeSpanVariation = 0.1
        ps.particleVelocity = speed; ps.particleVelocityVariation = speed * 0.6
        ps.spreadingAngle = 180
        ps.particleSize = 0.03; ps.particleSizeVariation = 0.015
        ps.particleColor = color
        ps.blendMode = .additive
        ps.acceleration = SCNVector3(0, -5, 0)
        ps.isLightingEnabled = false
        let n = SCNNode(); n.simdPosition = p
        n.addParticleSystem(ps)
        sceneView.scene.rootNode.addChildNode(n)
        n.runAction(.sequence([.wait(duration: 1), .removeFromParentNode()]))
    }

    // ———————————————————————————— الغرف

    private func cleanName() -> String {
        let n = String((nameField.text ?? "").trimmingCharacters(in: .whitespaces).prefix(16))
        let name = n.isEmpty ? "لاعب \(Int.random(in: 10...99))" : n
        UserDefaults.standard.set(name, forKey: "ibra_name")
        return name
    }

    @objc private func startSolo() {
        guard !connecting, game == nil else { return }
        view.endEditing(true)
        let g = Game(myId: myId, myName: cleanName())
        g.offline = true; g.isHost = true; g.hostId = myId; g.inRoom = true
        g.chosenWeapon = chosenWeapon; g.color = 0
        g.botCount = UserDefaults.standard.object(forKey: "ibra_bots") as? Int ?? 4
        g.resetLobby()
        game = g
        reanchor()
    }

    @objc private func createRoom() {
        guard !connecting else { return }
        view.endEditing(true)
        let name = cleanName()
        connecting = true; refreshUI()
        DispatchQueue.global().async {
            var err: String?
            var ok = false
            for _ in 0..<4 {
                let code = String(Int.random(in: 1000...9999))
                let (g, exists) = self.openRoom(code: code, name: name)
                guard let gg = g else { err = "تعذر الاتصال — تأكد من الإنترنت"; break }
                if exists { gg.mqtt?.close(); continue }
                DispatchQueue.main.sync {
                    gg.isHost = true; gg.hostId = self.myId; gg.phase = .lobby
                    gg.pickColor(); gg.inRoom = true; gg.sendRoom()
                }
                ok = true; break
            }
            if !ok && err == nil { err = "تعذر إنشاء الغرفة" }
            DispatchQueue.main.async { self.connecting = false; if let e = err { self.toast(e, GameViewController.red) } }
        }
    }

    @objc private func joinRoom() {
        guard !connecting else { return }
        let code = (codeField.text ?? "").trimmingCharacters(in: .whitespaces)
        guard code.count == 4 else { toast("الكود لازم 4 أرقام", GameViewController.red); return }
        view.endEditing(true)
        let name = cleanName()
        connecting = true; refreshUI()
        DispatchQueue.global().async {
            let (g, exists) = self.openRoom(code: code, name: name)
            DispatchQueue.main.async {
                self.connecting = false
                guard let g = g else { self.toast("تعذر الاتصال — تأكد من الإنترنت", GameViewController.red); return }
                if !exists { self.toast("الغرفة غير موجودة — تأكد من الكود", GameViewController.red); self.closeGame(g); return }
                if g.players.count >= Rules.maxPlayers { self.toast("الغرفة ممتلئة", GameViewController.red); self.closeGame(g); return }
                g.pickColor(); g.inRoom = true
            }
        }
    }

    private final class Flag { private let l = NSLock(); private var v = false
        var value: Bool { get { l.lock(); defer { l.unlock() }; return v } set { l.lock(); v = newValue; l.unlock() } } }

    /// خيط خلفي: يتصل ويشترك وينتظر شوية. يرجع (اللعبة، هل الغرفة موجودة).
    private func openRoom(code: String, name: String) -> (Game?, Bool) {
        let g = Game(myId: myId, myName: name)
        g.code = code
        g.chosenWeapon = chosenWeapon
        g.resetLobby()
        let seen = Flag()
        let base = g.base
        let m = Mqtt(clientId: "ibralt-\(myId)-\(Int.random(in: 0..<1000))", willTopic: base + "bye", willPayload: Data(myId.utf8),
                     onMessage: { t, p in
                        if t == base + "room" && !p.isEmpty { seen.value = true }
                        DispatchQueue.main.async { g.handle(t, p) }
                     },
                     onLost: { [weak self] in
                        DispatchQueue.main.async {
                            guard let self = self, self.game === g else { return }
                            self.toast("انقطع الاتصال بالغرفة", GameViewController.red); self.leaveRoom(sendBye: false)
                        }
                     })
        g.mqtt = m
        guard m.connectBlocking() else { return (nil, false) }
        m.subscribe(base + "#")
        DispatchQueue.main.sync { self.game = g; self.reanchor() }
        let until = Date() + 2.5
        while Date() < until && !seen.value { Thread.sleep(forTimeInterval: 0.1) }
        if seen.value { Thread.sleep(forTimeInterval: 0.9) }
        var still = false
        DispatchQueue.main.sync { still = self.game === g }
        return still ? (g, seen.value) : (nil, false)
    }

    private func closeGame(_ g: Game) { g.mqtt?.close(); if game === g { game = nil } }

    @objc private func leaveTapped() { leaveRoom(sendBye: true) }

    private func leaveRoom(sendBye: Bool) {
        guard let g = game else { return }
        game = nil
        reanchor()
        if g.offline { return }
        let m = g.mqtt
        DispatchQueue.global().async {
            if sendBye { m?.publish(g.base + "bye", text: g.myId) }
            if g.isHost { m?.publish(g.base + "room", Data(), retain: true) }
            Thread.sleep(forTimeInterval: 0.15)
            m?.close()
        }
    }

    // ———————————————————————————— اللمس

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        view.endEditing(true)
        guard let g = game, g.inRoom else { return }
        if g.frame == nil {
            if mode == .manual && !manualPlaced && reticleValid { manualPlaced = true; yawOffset = 0; yawSlider.value = 0 }
            return
        }
        fire()
    }

    @objc private func fireTapped() { fire() }
    @objc private func ffaTapped() { if let g = game { g.hostSetModes(teams: false, floor: g.floorWeapons) } }
    @objc private func teamsTapped() { if let g = game { g.hostSetModes(teams: true, floor: g.floorWeapons) } }
    @objc private func ownTapped() { if let g = game { g.hostSetModes(teams: g.teamsMode, floor: false) } }
    @objc private func floorTapped() { if let g = game { g.hostSetModes(teams: g.teamsMode, floor: true) } }
    @objc private func botsMinus() { if let g = game { g.botCount = max(1, g.botCount - 1); UserDefaults.standard.set(g.botCount, forKey: "ibra_bots") } }
    @objc private func botsPlus() { if let g = game { g.botCount = min(8, g.botCount + 1); UserDefaults.standard.set(g.botCount, forKey: "ibra_bots") } }
    @objc private func teamTapped() { game?.switchTeam() }
    @objc private func enemyZombies() { game?.zombies = true }
    @objc private func enemyPeople() { game?.zombies = false }
    @objc private func dashTapped() { game?.dashRequested = true }
    @objc private func pickerTapped() { refreshPicker(); picker.isHidden = false }
    @objc private func pickerDone() { picker.isHidden = true }
    @objc private func weaponTapped(_ b: UIButton) { chosenWeapon = b.tag; game?.chooseWeapon(b.tag); refreshPicker() }
    @objc private func buyAmmo() { game?.buy(0) }
    @objc private func buyArmor() { game?.buy(1) }
    @objc private func buyHeal() { game?.buy(2) }
    @objc private func placeShopTapped() {
        guard let g = game, let f = g.frame, let pov = sceneView.pointOfView else { return }
        var pos: V3?
        let c = CGPoint(x: sceneView.bounds.midX, y: sceneView.bounds.midY)
        if let q = sceneView.raycastQuery(from: c, allowing: .existingPlaneGeometry, alignment: .vertical),
           let hit = sceneView.session.raycast(q).first {
            let t = hit.worldTransform
            let n = V3(t.columns.1.x, t.columns.1.y, t.columns.1.z)
            pos = V3(t.columns.3.x, t.columns.3.y, t.columns.3.z) + V3(n.x, 0, n.z) * 0.05
        }
        if pos == nil {
            let cp = pov.simdWorldPosition, fw = pov.simdWorldFront
            pos = V3(cp.x, cp.y - 0.25, cp.z) + V3(fw.x, 0, fw.z).norm * 1.2
        }
        let sp = f.toShared(pos!)
        g.placeShop(sp, yaw: yawOf(V3(g.myShared.x - sp.x, 0, g.myShared.z - sp.z)))
    }
    @objc private func reloadTapped() { game?.startReload() }
    @objc private func placeTapped() { if reticleValid { manualPlaced = true; yawOffset = 0; yawSlider.value = 0 } }
    @objc private func confirmTapped() { if manualPlaced { confirmAnchor() } }
    @objc private func redoTapped() { resetFlow() }
    @objc private func markerMode() { mode = .marker; resetFlow() }
    @objc private func manualMode() { mode = .manual; resetFlow() }
    @objc private func yawChanged() { yawOffset = yawSlider.value }
    @objc private func startTapped() { game?.hostStartRound() }
    @objc private func lobbyTapped() { game?.hostBackToLobby() }
    @objc private func reanchorTapped() { reanchor() }
    @objc private func aboutTapped() { about.isHidden = false }
    @objc private func closeAbout() { about.isHidden = true }
    @objc private func openSite() { open(GameViewController.site) }
    @objc private func openTelegram() { open(GameViewController.telegram) }
    @objc private func openTiktok() { open(GameViewController.tiktok) }
    private func open(_ s: String) { if let u = URL(string: s) { UIApplication.shared.open(u) } }

    func textFieldShouldReturn(_ textField: UITextField) -> Bool { textField.resignFirstResponder(); return true }

    // ———————————————————————————— تحديث الواجهة

    private func refreshUI() {
        let g = game
        if let gg = g, gg.roomClosed { toast("المضيف سكّر الغرفة", GameViewController.red); leaveRoom(sendBye: false); return }
        let inRoom = g?.inRoom ?? false
        let anchored = inRoom && g!.anchored
        menu.isHidden = inRoom || connecting || !picker.isHidden
        shopPanel.isHidden = !(anchored && g!.nearShop && g!.phase != .ended && g!.phase != .lobby)
        connectingView.isHidden = !connecting
        anchoring.isHidden = !(inRoom && !anchored)
        lobby.isHidden = !(anchored && g!.phase == .lobby)
        hud.isHidden = !(anchored && g!.phase != .ended)
        ended.isHidden = !(anchored && g!.phase == .ended)
        crosshair.isHidden = hud.isHidden
        labelsLayer.isHidden = !anchored

        guard let gm = g else { return }
        if !anchoring.isHidden { refreshAnchoring(gm) }
        if !lobby.isHidden { refreshLobby(gm) }
        if !hud.isHidden { refreshHud(gm) }
        if !ended.isHidden { refreshEnded(gm) }
    }

    private func refreshAnchoring(_ g: Game) {
        anchorCode.text = g.offline ? "لعب فردي" : "كود الغرفة: \(g.code)"
        style(modeMarker, on: mode == .marker); style(modeManual, on: mode == .manual)
        anchorWarn.text = trackingHint ?? (hasFloor ? "" : "حرّك الموبايل ببطء على الأرضية حتى يتعرف عليها")
        if mode == .marker {
            anchorTitle.text = "وجّه الكاميرا على علامة IBRA"
            anchorHint.text = "اطبع العلامة وحطها على الأرض أو الجدار\nكل اللاعبين يمسحون نفس العلامة"
            markerBar.isHidden = false; markerBar.progress = markerProgress
            yawSlider.isHidden = true; placeBtn.isHidden = true; confirmBtn.isHidden = true; redoBtn.isHidden = true
        } else if !manualPlaced {
            anchorTitle.text = "١) حدد نقطة على الأرض"
            anchorHint.text = "كل اللاعبين يحددون نفس النقطة الحقيقية\n(مثلاً علامة X بشريط لاصق)"
            markerBar.isHidden = true; yawSlider.isHidden = true; placeBtn.isHidden = false; confirmBtn.isHidden = true; redoBtn.isHidden = true
            placeBtn.alpha = reticleValid ? 1 : 0.45
        } else {
            anchorTitle.text = "٢) وجّه السهم الأصفر"
            anchorHint.text = "دوّر السهم باتجاه نفس المَعلم للكل\n(الباب أو الشباك) ثم ثبّت"
            markerBar.isHidden = true; yawSlider.isHidden = false; placeBtn.isHidden = true; confirmBtn.isHidden = false; redoBtn.isHidden = false
        }
    }

    private func refreshLobby(_ g: Game) {
        lobbyTitle.text = g.offline ? "لعب فردي" : "اللوبي — كود الغرفة: \(g.code)"
        startBtn.isHidden = !g.isHost; lobbyWait.isHidden = g.isHost
        matchRow.isHidden = !(g.isHost && !g.offline); weaponRow.isHidden = !g.isHost; botRow.isHidden = !g.offline
        shopBtn.isHidden = !g.isHost; teamBtn.isHidden = !(g.teamsMode && !g.offline)
        style(modeFfa, on: !g.teamsMode); style(modeTeams, on: g.teamsMode)
        style(wOwn, on: !g.floorWeapons); style(wFloor, on: g.floorWeapons)
        botText.text = "عدد الخصوم: \(g.botCount)"
        enemyRow.isHidden = !g.offline
        style(enemyZ, on: g.zombies); style(enemyP, on: !g.zombies)
        let mm = g.teamsMode ? "فرق" : "ضد الكل", wm = g.floorWeapons ? "الأسلحة على الأرض" : "سلاحك معك"
        let shopTxt = g.shop == nil ? "المتجر: فوك نقطة التثبيت" : "المتجر: منحط"
        lobbyInfo.text = "\(mm)  •  \(wm)\nسلاحك: \(Weapons.of(g.chosenWeapon)?.name ?? "-")  •  \(shopTxt)"
        lobbyList.arrangedSubviews.forEach { $0.removeFromSuperview() }
        if g.offline { return }
        func row(_ n: String, _ c: UIColor, _ tag: String, _ ready: Bool) {
            lobbyList.addArrangedSubview(label("•  \(n)\(tag)  —  \(ready ? "جاهز" : "يثبت المكان...")", 15, c, align: .natural))
        }
        row(g.myName, g.myColor, (g.isHost ? "  (المضيف)" : "") + "  (أنت)", true)
        for p in g.players.values { row(p.name, g.colorOf(p), p.id == g.hostId ? "  (المضيف)" : "", p.anchored) }
        lobbyList.addArrangedSubview(label("\(g.players.count + 1) / \(Rules.maxPlayers) لاعب", 12, UIColor(white: 1, alpha: 0.5)))
    }

    private func refreshHud(_ g: Game) {
        let f = Float(g.hp) / Float(Rules.maxHP)
        hpBar.progress = f
        hpBar.progressTintColor = f > 0.5 ? GameViewController.lime : (f > 0.25 ? GameViewController.yellow : GameViewController.red)
        hpText.text = "\(g.hp)"
        scoreText.text = "إقصاء \(g.elims) • إصابات \(g.tags)"
        switch g.phase {
        case .lobby: timerText.text = "--:--"; timerText.textColor = .white
        case .countdown: timerText.text = "3:00"
        default:
            let s = Int(ceil(g.timeLeft))
            timerText.text = String(format: "%d:%02d", s / 60, s % 60)
            timerText.textColor = s <= 10 ? GameViewController.red : .white
        }
        roomSmall.text = g.code
        let res = g.reserve >= 999 ? "∞" : "\(g.reserve)"
        ammoText.text = g.weapon < 0 ? "—" : (g.reloading ? "..." : "\(g.ammo) | \(res)")
        weaponName.text = Weapons.of(g.weapon)?.name ?? "بدون سلاح"
        walletText.text = "رصيد \(g.coins)" + (g.armor > 0 ? "  •  درع \(g.armor)" : "")
        ammoText.textColor = g.ammo <= 3 ? GameViewController.red : .white
        if let r = g.reloadEnd, g.reloading { reloadBar.progress = Float(1 - r.timeIntervalSinceNow / Rules.reload) } else { reloadBar.progress = 0 }
        fireBtn.alpha = g.canFire && !g.reloading ? 1 : 0.45
        countdown.isHidden = g.phase != .countdown
        if g.phase == .countdown { countdown.text = "\(Int(ceil(g.timeLeft)))" }
        practice.isHidden = g.phase != .lobby
        deathView.isHidden = g.alive
        if !g.alive { deathSub.text = "ترجع خلال \(Int(ceil(max(0, g.respawnAt.timeIntervalSinceNow))))" }
    }

    private func refreshEnded(_ g: Game) {
        var rows: [(String, UIColor, Int, Int, Int)] = [(g.myName + " (أنت)", g.myColor, g.elims, g.tags, g.deaths)]
        for p in g.players.values { rows.append((p.name, g.colorOf(p), p.elims, p.tags, p.deaths)) }
        rows.sort { (a, b) -> Bool in
            if a.2 != b.2 { return a.2 > b.2 }
            if a.3 != b.3 { return a.3 > b.3 }
            return a.4 < b.4
        }
        if g.teamsMode {
            var r = g.team == 0 ? g.elims : 0, b = g.team == 1 ? g.elims : 0
            for p in g.players.values { if p.team == 0 { r += p.elims } else { b += p.elims } }
            if r == b { winner.text = "تعادل! \(r) — \(b)"; winner.textColor = GameViewController.yellow }
            else { let w = r > b ? 0 : 1; winner.text = "فاز \(Rules.teamNames[w])  (\(r) — \(b))"; winner.textColor = Rules.teamColors[w] }
        } else { winner.text = "الفائز: \(rows[0].0)"; winner.textColor = GameViewController.yellow }
        scoreTable.arrangedSubviews.forEach { $0.removeFromSuperview() }
        scoreTable.addArrangedSubview(scoreRow("اللاعب", "إقصاء", "إصابات", "موت", UIColor(white: 1, alpha: 0.6), header: true))
        for (i, r) in rows.enumerated() { scoreTable.addArrangedSubview(scoreRow("\(i + 1). \(r.0)", "\(r.2)", "\(r.3)", "\(r.4)", r.1, header: false)) }
        againBtn.isHidden = !g.isHost; backLobbyBtn.isHidden = !g.isHost; endWait.isHidden = g.isHost
    }

    // ———————————————————————————— بناء الواجهة

    private func buildUI() {
        func full(_ v: UIView) {
            v.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(v)
            NSLayoutConstraint.activate([v.leadingAnchor.constraint(equalTo: view.leadingAnchor), v.trailingAnchor.constraint(equalTo: view.trailingAnchor),
                                         v.topAnchor.constraint(equalTo: view.topAnchor), v.bottomAnchor.constraint(equalTo: view.bottomAnchor)])
        }
        view.semanticContentAttribute = .forceRightToLeft
        full(labelsLayer)
        hurtView.backgroundColor = GameViewController.red; hurtView.alpha = 0; hurtView.isUserInteractionEnabled = false
        full(hurtView)
        crosshair.translatesAutoresizingMaskIntoConstraints = false; crosshair.isUserInteractionEnabled = false
        view.addSubview(crosshair)
        NSLayoutConstraint.activate([crosshair.centerXAnchor.constraint(equalTo: view.centerXAnchor), crosshair.centerYAnchor.constraint(equalTo: view.centerYAnchor),
                                     crosshair.widthAnchor.constraint(equalToConstant: 120), crosshair.heightAnchor.constraint(equalToConstant: 120)])

        full(hud); buildHud()
        full(lobby); buildLobby()
        full(anchoring); buildAnchoring()
        full(ended); buildEnded()
        full(menu); buildMenu()
        full(connectingView)
        connectingView.backgroundColor = UIColor(red: 0.02, green: 0.02, blue: 0.1, alpha: 0.93)
        let cl = label("جارِ الاتصال...", 28, GameViewController.cyan); center(cl, in: connectingView)
        buildShopPanel()
        full(picker); buildPicker(); picker.isHidden = true
        full(about); buildAbout()

        toastStack.axis = .vertical; toastStack.alignment = .center; toastStack.spacing = 2
        toastStack.translatesAutoresizingMaskIntoConstraints = false; toastStack.isUserInteractionEnabled = false
        view.addSubview(toastStack)
        NSLayoutConstraint.activate([toastStack.centerXAnchor.constraint(equalTo: view.centerXAnchor),
                                     toastStack.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 140),
                                     toastStack.widthAnchor.constraint(equalTo: view.widthAnchor, constant: -24)])

        fatal.numberOfLines = 0; fatal.textAlignment = .center; fatal.textColor = .white; fatal.font = .boldSystemFont(ofSize: 18)
        fatal.backgroundColor = UIColor(red: 0.02, green: 0.02, blue: 0.1, alpha: 0.93); fatal.isHidden = true
        full(fatal)
        [connectingView, anchoring, lobby, hud, ended, about].forEach { $0.isHidden = true }
    }

    private func buildMenu() {
        menu.backgroundColor = UIColor(red: 0.02, green: 0.02, blue: 0.1, alpha: 0.85)
        let s = stack(spacing: 10)
        let title = label("ليزر IBRA", 46, GameViewController.cyan)
        title.layer.shadowColor = GameViewController.cyan.cgColor; title.layer.shadowRadius = 12; title.layer.shadowOpacity = 0.9; title.layer.shadowOffset = .zero
        s.addArrangedSubview(title)
        s.addArrangedSubview(label("IBRA LASER TAG AR", 17, GameViewController.magenta))
        s.addArrangedSubview(label("حرب ليزر بالواقع المعزز — بالمكتب أو بالبيت", 14, UIColor(white: 1, alpha: 0.75)))
        s.setCustomSpacing(24, after: s.arrangedSubviews.last!)
        s.addArrangedSubview(label("اسمك", 14, UIColor(white: 1, alpha: 0.6)))
        field(nameField, "اكتب اسمك", number: false)
        nameField.text = UserDefaults.standard.string(forKey: "ibra_name")
        s.addArrangedSubview(nameField)
        s.addArrangedSubview(button("لعب فردي ضد الزومبي والناس", GameViewController.lime, GameViewController.ink, #selector(startSolo)))
        s.addArrangedSubview(button("إنشاء غرفة أونلاين", GameViewController.magenta, .white, #selector(createRoom)))
        s.addArrangedSubview(label("— أو انضم بكود الغرفة —", 13, UIColor(white: 1, alpha: 0.5)))
        field(codeField, "0000", number: true)
        s.addArrangedSubview(codeField)
        s.addArrangedSubview(button("انضمام", GameViewController.cyan, GameViewController.ink, #selector(joinRoom)))
        s.setCustomSpacing(20, after: s.arrangedSubviews.last!)
        s.addArrangedSubview(button("اختيار السلاح", GameViewController.gold, GameViewController.ink, #selector(pickerTapped), h: 50))
        s.addArrangedSubview(button("حول", GameViewController.panel2, .white, #selector(aboutTapped), h: 46))
        scrollWrap(s, in: menu, width: 440)
    }

    /// يحط المحتوى بنص الشاشة داخل سكرول (الشاشة أفقية والطول قليل).
    private func scrollWrap(_ s: UIView, in p: UIView, width: CGFloat) {
        let sv = UIScrollView(); sv.translatesAutoresizingMaskIntoConstraints = false
        s.translatesAutoresizingMaskIntoConstraints = false; sv.addSubview(s); p.addSubview(sv)
        let cy = s.centerYAnchor.constraint(equalTo: sv.frameLayoutGuide.centerYAnchor); cy.priority = .defaultLow
        NSLayoutConstraint.activate([
            sv.topAnchor.constraint(equalTo: p.safeAreaLayoutGuide.topAnchor), sv.bottomAnchor.constraint(equalTo: p.safeAreaLayoutGuide.bottomAnchor),
            sv.leftAnchor.constraint(equalTo: p.leftAnchor), sv.rightAnchor.constraint(equalTo: p.rightAnchor),
            s.topAnchor.constraint(greaterThanOrEqualTo: sv.contentLayoutGuide.topAnchor, constant: 14),
            s.bottomAnchor.constraint(lessThanOrEqualTo: sv.contentLayoutGuide.bottomAnchor, constant: -14),
            s.topAnchor.constraint(equalTo: sv.contentLayoutGuide.topAnchor, constant: 14).withPriority(.defaultHigh),
            s.bottomAnchor.constraint(equalTo: sv.contentLayoutGuide.bottomAnchor, constant: -14).withPriority(.defaultHigh),
            s.centerXAnchor.constraint(equalTo: sv.frameLayoutGuide.centerXAnchor),
            s.widthAnchor.constraint(equalToConstant: width), cy])
    }

    private func buildAnchoring() {
        let top = card()
        [anchorCode, anchorTitle, anchorHint, anchorWarn].forEach { top.addArrangedSubview($0) }
        styleLabel(anchorCode, 24, GameViewController.yellow); styleLabel(anchorTitle, 19, .white)
        styleLabel(anchorHint, 14, UIColor(white: 1, alpha: 0.8)); styleLabel(anchorWarn, 14, GameViewController.red)
        modeMarker = button("علامة مطبوعة", GameViewController.panel2, .white, #selector(markerMode), h: 44, size: 14)
        modeManual = button("تحديد يدوي", GameViewController.panel2, .white, #selector(manualMode), h: 44, size: 14)
        top.addArrangedSubview(hstack([modeMarker, modeManual]))
        top.translatesAutoresizingMaskIntoConstraints = false; anchoring.addSubview(top)
        NSLayoutConstraint.activate([top.topAnchor.constraint(equalTo: anchoring.safeAreaLayoutGuide.topAnchor, constant: 8),
                                     top.rightAnchor.constraint(equalTo: anchoring.safeAreaLayoutGuide.rightAnchor, constant: -10),
                                     top.widthAnchor.constraint(equalToConstant: 360)])

        let ring = UIView(); ring.layer.borderColor = UIColor.white.cgColor; ring.layer.borderWidth = 3; ring.layer.cornerRadius = 23
        ring.isUserInteractionEnabled = false
        ring.translatesAutoresizingMaskIntoConstraints = false; anchoring.addSubview(ring)
        NSLayoutConstraint.activate([ring.centerXAnchor.constraint(equalTo: anchoring.centerXAnchor), ring.centerYAnchor.constraint(equalTo: anchoring.centerYAnchor),
                                     ring.widthAnchor.constraint(equalToConstant: 46), ring.heightAnchor.constraint(equalToConstant: 46)])

        let bottom = card()
        markerBar.progressTintColor = GameViewController.lime; markerBar.trackTintColor = GameViewController.panel2
        markerBar.heightAnchor.constraint(equalToConstant: 10).isActive = true
        bottom.addArrangedSubview(markerBar)
        yawSlider.minimumValue = -180; yawSlider.maximumValue = 180; yawSlider.value = 0
        yawSlider.tintColor = GameViewController.yellow; yawSlider.thumbTintColor = GameViewController.yellow
        yawSlider.addTarget(self, action: #selector(yawChanged), for: .valueChanged)
        bottom.addArrangedSubview(yawSlider)
        placeBtn = button("ضع النقطة هنا", GameViewController.yellow, GameViewController.ink, #selector(placeTapped))
        confirmBtn = button("تثبيت المكان", GameViewController.lime, GameViewController.ink, #selector(confirmTapped))
        redoBtn = button("إعادة", GameViewController.panel2, .white, #selector(redoTapped), h: 44, size: 14)
        bottom.addArrangedSubview(placeBtn); bottom.addArrangedSubview(confirmBtn)
        bottom.addArrangedSubview(hstack([button("خروج", GameViewController.red, .white, #selector(leaveTapped), h: 44, size: 14), redoBtn]))
        bottom.translatesAutoresizingMaskIntoConstraints = false; anchoring.addSubview(bottom)
        NSLayoutConstraint.activate([bottom.bottomAnchor.constraint(equalTo: anchoring.safeAreaLayoutGuide.bottomAnchor, constant: -8),
                                     bottom.leftAnchor.constraint(equalTo: anchoring.safeAreaLayoutGuide.leftAnchor, constant: 10),
                                     bottom.widthAnchor.constraint(equalToConstant: 320)])
    }

    private func buildLobby() {
        let c = card()
        styleLabel(lobbyTitle, 20, GameViewController.yellow); c.addArrangedSubview(lobbyTitle)
        styleLabel(lobbyInfo, 13, UIColor(white: 1, alpha: 0.8)); c.addArrangedSubview(lobbyInfo)
        modeFfa = button("ضد الكل", GameViewController.panel2, .white, #selector(ffaTapped), h: 42, size: 14)
        modeTeams = button("فريقين", GameViewController.panel2, .white, #selector(teamsTapped), h: 42, size: 14)
        matchRow = hstack([modeFfa, modeTeams]); c.addArrangedSubview(matchRow)
        wOwn = button("سلاحك معك", GameViewController.panel2, .white, #selector(ownTapped), h: 42, size: 14)
        wFloor = button("الأسلحة على الأرض", GameViewController.panel2, .white, #selector(floorTapped), h: 42, size: 14)
        weaponRow = hstack([wOwn, wFloor]); c.addArrangedSubview(weaponRow)
        styleLabel(botText, 15, .white)
        let minus = button("−", GameViewController.panel2, .white, #selector(botsMinus), h: 42, size: 20)
        let plus = button("+", GameViewController.panel2, .white, #selector(botsPlus), h: 42, size: 20)
        botRow = UIStackView(arrangedSubviews: [minus, botText, plus]); botRow.axis = .horizontal; botRow.spacing = 8
        minus.widthAnchor.constraint(equalToConstant: 52).isActive = true; plus.widthAnchor.constraint(equalToConstant: 52).isActive = true
        c.addArrangedSubview(botRow)
        enemyZ = button("الخصوم: زومبي", GameViewController.panel2, .white, #selector(enemyZombies), h: 42, size: 14)
        enemyP = button("الخصوم: ناس مسلحين", GameViewController.panel2, .white, #selector(enemyPeople), h: 42, size: 14)
        enemyRow = hstack([enemyZ, enemyP]); c.addArrangedSubview(enemyRow)
        shopBtn = button("ضع متجر الحايط حيث تأشر", GameViewController.gold, GameViewController.ink, #selector(placeShopTapped), h: 42, size: 13)
        c.addArrangedSubview(hstack([shopBtn, button("اختيار السلاح", GameViewController.panel2, .white, #selector(pickerTapped), h: 42, size: 14)]))
        teamBtn = button("بدّل فريقي", GameViewController.panel2, .white, #selector(teamTapped), h: 42, size: 14)
        c.addArrangedSubview(teamBtn)
        lobbyList.axis = .vertical; lobbyList.spacing = 3; c.addArrangedSubview(lobbyList)
        startBtn = button("ابدأ الجولة (3 دقائق)", GameViewController.lime, GameViewController.ink, #selector(startTapped), h: 54)
        c.addArrangedSubview(startBtn)
        styleLabel(lobbyWait, 16, GameViewController.cyan); lobbyWait.text = "بانتظار المضيف يبدأ الجولة..."
        c.addArrangedSubview(lobbyWait)
        c.addArrangedSubview(hstack([button("خروج", GameViewController.red, .white, #selector(leaveTapped), h: 42, size: 14),
                                     button("إعادة تثبيت المكان", GameViewController.panel2, .white, #selector(reanchorTapped), h: 42, size: 14)]))
        let sv = UIScrollView(); sv.translatesAutoresizingMaskIntoConstraints = false
        c.translatesAutoresizingMaskIntoConstraints = false; sv.addSubview(c); lobby.addSubview(sv)
        let hc = sv.heightAnchor.constraint(equalTo: c.heightAnchor); hc.priority = .defaultLow
        NSLayoutConstraint.activate([
            c.topAnchor.constraint(equalTo: sv.contentLayoutGuide.topAnchor), c.bottomAnchor.constraint(equalTo: sv.contentLayoutGuide.bottomAnchor),
            c.leadingAnchor.constraint(equalTo: sv.frameLayoutGuide.leadingAnchor), c.trailingAnchor.constraint(equalTo: sv.frameLayoutGuide.trailingAnchor),
            sv.rightAnchor.constraint(equalTo: lobby.safeAreaLayoutGuide.rightAnchor, constant: -10), sv.widthAnchor.constraint(equalToConstant: 400),
            sv.bottomAnchor.constraint(equalTo: lobby.safeAreaLayoutGuide.bottomAnchor, constant: -8),
            sv.topAnchor.constraint(greaterThanOrEqualTo: lobby.safeAreaLayoutGuide.topAnchor, constant: 8), hc])
    }

    private func buildPicker() {
        picker.backgroundColor = UIColor(red: 0.02, green: 0.02, blue: 0.1, alpha: 0.95)
        let s = stack(spacing: 8)
        s.addArrangedSubview(label("اختيار السلاح", 30, GameViewController.gold))
        s.addArrangedSubview(label("كل الأسلحة نفس الضرر — اختار اللي يعجبك", 14, UIColor(white: 1, alpha: 0.8)))
        let eraColors = [UIColor(red: 0.85, green: 0.65, blue: 0.36, alpha: 1), GameViewController.yellow, GameViewController.cyan]
        for era in 0..<3 {
            let h = label("أسلحة \(Weapons.eras[era])", 18, eraColors[era], align: .natural)
            s.addArrangedSubview(h); s.setCustomSpacing(6, after: h)
            for w in Weapons.all where w.era == era {
                let b = button(w.name, GameViewController.panel2, .white, #selector(weaponTapped(_:)), h: 48, size: 16)
                b.tag = w.id; weaponBtns.append(b); s.addArrangedSubview(b)
            }
            if let last = s.arrangedSubviews.last { s.setCustomSpacing(16, after: last) }
        }
        s.addArrangedSubview(button("تم", GameViewController.lime, GameViewController.ink, #selector(pickerDone), h: 54))
        let sv = UIScrollView(); sv.translatesAutoresizingMaskIntoConstraints = false
        s.translatesAutoresizingMaskIntoConstraints = false; sv.addSubview(s); picker.addSubview(sv)
        NSLayoutConstraint.activate([
            sv.topAnchor.constraint(equalTo: picker.safeAreaLayoutGuide.topAnchor), sv.bottomAnchor.constraint(equalTo: picker.safeAreaLayoutGuide.bottomAnchor),
            sv.leadingAnchor.constraint(equalTo: picker.leadingAnchor), sv.trailingAnchor.constraint(equalTo: picker.trailingAnchor),
            s.topAnchor.constraint(equalTo: sv.contentLayoutGuide.topAnchor, constant: 20), s.bottomAnchor.constraint(equalTo: sv.contentLayoutGuide.bottomAnchor, constant: -20),
            s.leadingAnchor.constraint(equalTo: sv.frameLayoutGuide.leadingAnchor, constant: 22), s.trailingAnchor.constraint(equalTo: sv.frameLayoutGuide.trailingAnchor, constant: -22)])
    }

    private func refreshPicker() { for b in weaponBtns { style(b, on: b.tag == chosenWeapon) } }

    private func buildShopPanel() {
        shopPanel.axis = .vertical; shopPanel.spacing = 6
        shopPanel.isLayoutMarginsRelativeArrangement = true; shopPanel.layoutMargins = UIEdgeInsets(top: 10, left: 10, bottom: 10, right: 10)
        shopPanel.backgroundColor = GameViewController.panel; shopPanel.layer.cornerRadius = 20
        shopPanel.addArrangedSubview(label("متجر الحايط", 15, GameViewController.yellow))
        let row = hstack([button("ذخيرة +\(Rules.ammoPack)  \(Rules.priceAmmo)", GameViewController.yellow, GameViewController.ink, #selector(buyAmmo), h: 46, size: 13),
                          button("درع +\(Rules.armorPack)  \(Rules.priceArmor)", uiColor(0x2E9BFF), .white, #selector(buyArmor), h: 46, size: 13),
                          button("صحة كاملة  \(Rules.priceHeal)", GameViewController.lime, GameViewController.ink, #selector(buyHeal), h: 46, size: 13)])
        row.spacing = 6
        shopPanel.addArrangedSubview(row)
        shopPanel.translatesAutoresizingMaskIntoConstraints = false; view.addSubview(shopPanel)
        NSLayoutConstraint.activate([shopPanel.centerXAnchor.constraint(equalTo: view.centerXAnchor),
                                     shopPanel.topAnchor.constraint(equalTo: view.safeAreaLayoutGuide.topAnchor, constant: 84),
                                     shopPanel.widthAnchor.constraint(equalToConstant: 470)])
        shopPanel.isHidden = true
    }

    private func buildHud() {
        let hp = card(pad: 12)
        let hpRow = hstack([label("الصحة", 13, UIColor(white: 1, alpha: 0.7)), hpText])
        styleLabel(hpText, 18, .white); hpText.text = "100"
        hp.addArrangedSubview(hpRow)
        hpBar.trackTintColor = GameViewController.panel2; hpBar.layer.cornerRadius = 5; hpBar.clipsToBounds = true
        hpBar.heightAnchor.constraint(equalToConstant: 12).isActive = true
        hp.addArrangedSubview(hpBar)
        styleLabel(scoreText, 11, GameViewController.yellow); hp.addArrangedSubview(scoreText)
        styleLabel(walletText, 11, GameViewController.cyan); hp.addArrangedSubview(walletText)
        hp.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(hp)
        let sa = hud.safeAreaLayoutGuide
        NSLayoutConstraint.activate([hp.topAnchor.constraint(equalTo: sa.topAnchor, constant: 10), hp.leadingAnchor.constraint(equalTo: hud.leadingAnchor, constant: 12),
                                     hp.widthAnchor.constraint(equalToConstant: 126)])

        let tc = card(pad: 8)
        styleLabel(timerText, 28, .white); timerText.font = .monospacedDigitSystemFont(ofSize: 28, weight: .heavy)
        styleLabel(roomSmall, 11, UIColor(white: 1, alpha: 0.6))
        tc.addArrangedSubview(timerText); tc.addArrangedSubview(roomSmall)
        tc.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(tc)
        NSLayoutConstraint.activate([tc.topAnchor.constraint(equalTo: sa.topAnchor, constant: 10), tc.centerXAnchor.constraint(equalTo: hud.centerXAnchor),
                                     tc.widthAnchor.constraint(equalToConstant: 94)])

        minimap.translatesAutoresizingMaskIntoConstraints = false; minimap.isUserInteractionEnabled = false; hud.addSubview(minimap)
        NSLayoutConstraint.activate([minimap.topAnchor.constraint(equalTo: sa.topAnchor, constant: 10), minimap.trailingAnchor.constraint(equalTo: hud.trailingAnchor, constant: -12),
                                     minimap.widthAnchor.constraint(equalToConstant: 112), minimap.heightAnchor.constraint(equalToConstant: 112)])

        styleLabel(practice, 15, GameViewController.cyan); practice.text = "وضع التدريب — بدون ضرر"
        center(practice, in: hud, dy: 90)

        // ——— تحكم مثل ألعاب القتال (الشاشة أفقية) ———
        let joy = Joystick { [weak self] x, y in self?.game?.joyX = x; self?.game?.joyY = y }
        joy.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(joy)
        NSLayoutConstraint.activate([joy.leftAnchor.constraint(equalTo: sa.leftAnchor, constant: 18), joy.bottomAnchor.constraint(equalTo: sa.bottomAnchor, constant: -12),
                                     joy.widthAnchor.constraint(equalToConstant: 150), joy.heightAnchor.constraint(equalToConstant: 150)])
        fireBtn = circle("رمي", GameViewController.magenta, .white, 120, 24, #selector(fireTapped))
        let reloadBtn = circle("تعبئة", GameViewController.panel2, .white, 72, 14, #selector(reloadTapped))
        let dashBtn = circle("تفادي", uiColor(0x2E9BFF), .white, 72, 14, #selector(dashTapped))
        for b in [fireBtn, reloadBtn, dashBtn] { b.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(b) }
        styleLabel(ammoText, 24, .white); ammoText.text = "12/12"
        styleLabel(weaponName, 13, GameViewController.gold)
        reloadBar.progressTintColor = GameViewController.yellow; reloadBar.trackTintColor = UIColor(white: 1, alpha: 0.15)
        let ammo = UIStackView(arrangedSubviews: [weaponName, ammoText, reloadBar]); ammo.axis = .vertical; ammo.alignment = .center; ammo.spacing = 3
        reloadBar.widthAnchor.constraint(equalToConstant: 96).isActive = true
        ammo.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(ammo)
        NSLayoutConstraint.activate([
            fireBtn.rightAnchor.constraint(equalTo: sa.rightAnchor, constant: -18), fireBtn.bottomAnchor.constraint(equalTo: sa.bottomAnchor, constant: -12),
            reloadBtn.rightAnchor.constraint(equalTo: fireBtn.leftAnchor, constant: -14), reloadBtn.bottomAnchor.constraint(equalTo: sa.bottomAnchor, constant: -8),
            dashBtn.rightAnchor.constraint(equalTo: fireBtn.leftAnchor, constant: 8), dashBtn.bottomAnchor.constraint(equalTo: reloadBtn.topAnchor, constant: -8),
            ammo.centerXAnchor.constraint(equalTo: fireBtn.centerXAnchor), ammo.bottomAnchor.constraint(equalTo: fireBtn.topAnchor, constant: -8)])

        styleLabel(countdown, 120, GameViewController.yellow); center(countdown, in: hud)

        deathView.backgroundColor = UIColor(red: 0.35, green: 0, blue: 0.05, alpha: 0.45); deathView.isUserInteractionEnabled = false
        deathView.translatesAutoresizingMaskIntoConstraints = false; hud.addSubview(deathView)
        NSLayoutConstraint.activate([deathView.leadingAnchor.constraint(equalTo: hud.leadingAnchor), deathView.trailingAnchor.constraint(equalTo: hud.trailingAnchor),
                                     deathView.topAnchor.constraint(equalTo: hud.topAnchor), deathView.bottomAnchor.constraint(equalTo: hud.bottomAnchor)])
        let ds = UIStackView(arrangedSubviews: [label("تم إقصاؤك!", 40, .white), deathSub]); ds.axis = .vertical; ds.alignment = .center
        styleLabel(deathSub, 22, GameViewController.yellow)
        center(ds, in: deathView)
        deathView.isHidden = true
    }

    private func buildEnded() {
        ended.backgroundColor = UIColor(red: 0.02, green: 0.02, blue: 0.1, alpha: 0.75)
        let c = card()
        c.addArrangedSubview(label("انتهت الجولة!", 34, GameViewController.cyan))
        styleLabel(winner, 22, GameViewController.yellow); c.addArrangedSubview(winner)
        scoreTable.axis = .vertical; scoreTable.spacing = 4; c.addArrangedSubview(scoreTable)
        againBtn = button("جولة جديدة", GameViewController.lime, GameViewController.ink, #selector(startTapped))
        backLobbyBtn = button("رجوع للوبي", GameViewController.panel2, .white, #selector(lobbyTapped), h: 50)
        c.addArrangedSubview(againBtn); c.addArrangedSubview(backLobbyBtn)
        styleLabel(endWait, 16, GameViewController.cyan); endWait.text = "بانتظار المضيف..."; c.addArrangedSubview(endWait)
        c.addArrangedSubview(button("خروج من الغرفة", GameViewController.red, .white, #selector(leaveTapped), h: 48, size: 15))
        scrollWrap(c, in: ended, width: 540)
    }

    private func buildAbout() {
        about.backgroundColor = UIColor(white: 0, alpha: 0.8)
        let c = card(pad: 26)
        c.addArrangedSubview(label("حول", 32, GameViewController.gold))
        c.addArrangedSubview(label("ليزر IBRA — IBRA LASER TAG AR", 16, .white))
        c.addArrangedSubview(label("برمجة وتطوير ابراهيم الخزرجي", 20, GameViewController.yellow))
        c.addArrangedSubview(button("موقع تطبيقاتي", GameViewController.gold, GameViewController.ink, #selector(openSite)))
        c.addArrangedSubview(button("تيليجرام ibraprogram", GameViewController.cyan, GameViewController.ink, #selector(openTelegram)))
        c.addArrangedSubview(button("تيك توك ibraprogram", GameViewController.magenta, .white, #selector(openTiktok)))
        let v = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""
        c.addArrangedSubview(label("v\(v)", 12, UIColor(white: 1, alpha: 0.5)))
        c.addArrangedSubview(button("إغلاق", GameViewController.panel2, .white, #selector(closeAbout), h: 50))
        c.translatesAutoresizingMaskIntoConstraints = false; about.addSubview(c)
        NSLayoutConstraint.activate([c.centerYAnchor.constraint(equalTo: about.centerYAnchor), c.leadingAnchor.constraint(equalTo: about.leadingAnchor, constant: 22),
                                     c.trailingAnchor.constraint(equalTo: about.trailingAnchor, constant: -22)])
    }

    // ———————————————————————————— أدوات الواجهة

    private func label(_ t: String, _ size: CGFloat, _ c: UIColor, align: NSTextAlignment = .center) -> UILabel {
        let l = UILabel(); l.text = t; styleLabel(l, size, c); l.textAlignment = align; return l
    }

    private func styleLabel(_ l: UILabel, _ size: CGFloat, _ c: UIColor) {
        l.font = .systemFont(ofSize: size, weight: .heavy); l.textColor = c; l.textAlignment = .center
        l.numberOfLines = 0; l.adjustsFontSizeToFitWidth = true; l.minimumScaleFactor = 0.6
        l.layer.shadowColor = UIColor.black.cgColor; l.layer.shadowRadius = 4; l.layer.shadowOpacity = 0.6; l.layer.shadowOffset = .zero
    }

    private func button(_ t: String, _ bg: UIColor, _ fg: UIColor, _ sel: Selector, h: CGFloat = 56, size: CGFloat = 18) -> UIButton {
        let b = UIButton(type: .system)
        b.setTitle(t, for: .normal); b.setTitleColor(fg, for: .normal); b.titleLabel?.font = .systemFont(ofSize: size, weight: .heavy)
        b.backgroundColor = bg; b.layer.cornerRadius = 18
        b.heightAnchor.constraint(equalToConstant: h).isActive = true
        b.addTarget(self, action: sel, for: .touchUpInside)
        b.addTarget(self, action: #selector(click), for: .touchDown)
        return b
    }

    @objc private func click() { sfx.play(.click) }

    private func circle(_ t: String, _ bg: UIColor, _ fg: UIColor, _ d: CGFloat, _ size: CGFloat, _ sel: Selector) -> UIButton {
        let b = button(t, bg, fg, sel, h: d, size: size)
        b.widthAnchor.constraint(equalToConstant: d).isActive = true
        b.layer.cornerRadius = d / 2; b.layer.borderWidth = 3; b.layer.borderColor = UIColor(white: 1, alpha: 0.33).cgColor
        b.layer.shadowColor = UIColor.black.cgColor; b.layer.shadowOpacity = 0.5; b.layer.shadowRadius = 8; b.layer.shadowOffset = CGSize(width: 0, height: 4)
        return b
    }

    private func style(_ b: UIButton, on: Bool) {
        b.backgroundColor = on ? GameViewController.yellow : GameViewController.panel2
        b.setTitleColor(on ? GameViewController.ink : .white, for: .normal)
    }

    private func field(_ f: UITextField, _ ph: String, number: Bool) {
        f.attributedPlaceholder = NSAttributedString(string: ph, attributes: [.foregroundColor: UIColor(white: 1, alpha: 0.35)])
        f.textColor = .white; f.textAlignment = .center; f.font = .systemFont(ofSize: 20, weight: .heavy)
        f.backgroundColor = GameViewController.panel2; f.layer.cornerRadius = 18
        f.keyboardType = number ? .numberPad : .default; f.returnKeyType = .done; f.delegate = self
        f.heightAnchor.constraint(equalToConstant: 56).isActive = true
    }

    private func stack(spacing: CGFloat) -> UIStackView {
        let s = UIStackView(); s.axis = .vertical; s.spacing = spacing; s.alignment = .fill; return s
    }

    private func hstack(_ v: [UIView]) -> UIStackView {
        let s = UIStackView(arrangedSubviews: v); s.axis = .horizontal; s.spacing = 12; s.distribution = .fillEqually; return s
    }

    private func card(pad: CGFloat = 16) -> UIStackView {
        let s = stack(spacing: 8)
        s.isLayoutMarginsRelativeArrangement = true
        s.layoutMargins = UIEdgeInsets(top: pad, left: pad, bottom: pad, right: pad)
        s.backgroundColor = GameViewController.panel
        s.layer.cornerRadius = 22; s.layer.borderWidth = 1; s.layer.borderColor = GameViewController.cyan.withAlphaComponent(0.2).cgColor
        return s
    }

    private func pinTop(_ v: UIView, in p: UIView) {
        v.translatesAutoresizingMaskIntoConstraints = false; p.addSubview(v)
        NSLayoutConstraint.activate([v.topAnchor.constraint(equalTo: p.safeAreaLayoutGuide.topAnchor, constant: 10),
                                     v.leadingAnchor.constraint(equalTo: p.leadingAnchor, constant: 12), v.trailingAnchor.constraint(equalTo: p.trailingAnchor, constant: -12)])
    }

    private func pinBottom(_ v: UIView, in p: UIView, constant: CGFloat) {
        v.translatesAutoresizingMaskIntoConstraints = false; p.addSubview(v)
        NSLayoutConstraint.activate([v.bottomAnchor.constraint(equalTo: p.safeAreaLayoutGuide.bottomAnchor, constant: constant),
                                     v.leadingAnchor.constraint(equalTo: p.leadingAnchor, constant: 12), v.trailingAnchor.constraint(equalTo: p.trailingAnchor, constant: -12)])
    }

    private func center(_ v: UIView, in p: UIView, dy: CGFloat = 0) {
        v.translatesAutoresizingMaskIntoConstraints = false; p.addSubview(v)
        NSLayoutConstraint.activate([v.centerXAnchor.constraint(equalTo: p.centerXAnchor), v.centerYAnchor.constraint(equalTo: p.centerYAnchor, constant: dy)])
    }

    private func scoreRow(_ a: String, _ b: String, _ c: String, _ d: String, _ color: UIColor, header: Bool) -> UIView {
        let sz: CGFloat = header ? 12 : 16
        let first = label(a, sz, color, align: .natural)
        let rest = [b, c, d].map { label($0, sz, color) }
        let s = UIStackView(arrangedSubviews: [first] + rest); s.axis = .horizontal; s.spacing = 6
        first.widthAnchor.constraint(equalTo: s.widthAnchor, multiplier: 0.42).isActive = true
        s.distribution = .fill
        rest.forEach { $0.widthAnchor.constraint(equalTo: rest[0].widthAnchor).isActive = true }
        s.isLayoutMarginsRelativeArrangement = true; s.layoutMargins = UIEdgeInsets(top: 6, left: 10, bottom: 6, right: 10)
        if !header { s.backgroundColor = UIColor(white: 1, alpha: 0.08); s.layer.cornerRadius = 12 }
        return s
    }

    private func toast(_ msg: String, _ c: UIColor) {
        let l = label(msg, 18, c)
        toastStack.insertArrangedSubview(l, at: 0)
        while toastStack.arrangedSubviews.count > 4 { toastStack.arrangedSubviews.last?.removeFromSuperview() }
        UIView.animate(withDuration: 0.5, delay: 2, options: [], animations: { l.alpha = 0 }) { _ in l.removeFromSuperview() }
    }

    private func flashHurt() {
        hurtView.layer.removeAllAnimations(); hurtView.alpha = 0.4
        UIView.animate(withDuration: 0.5) { self.hurtView.alpha = 0 }
    }

    private func haptic(heavy: Bool) {
        if heavy { UINotificationFeedbackGenerator().notificationOccurred(.error) }
        else { UIImpactFeedbackGenerator(style: .medium).impactOccurred() }
    }
}

// ———————————————————————————— مواد ومجسمات

/// شخصيات مكتبة IBRA-3D-LIBRARY بصيغة .ibm (تحويل tools/convert_chars.py).
enum CharModels {
    private static var cache: [Int: SCNGeometry] = [:]
    private static var failed = Set<Int>()

    static func geometry(_ i: Int) -> SCNGeometry? {
        if let g = cache[i] { return g }
        guard !failed.contains(i), i >= 0, i < Rules.chars.count,
              let url = Bundle.main.url(forResource: Rules.chars[i], withExtension: "ibm", subdirectory: "chars")
                ?? Bundle.main.url(forResource: Rules.chars[i], withExtension: "ibm"),
              let d = try? Data(contentsOf: url), d.count > 16 else { failed.insert(i); return nil }
        let b = [UInt8](d)
        func u32(_ o: Int) -> Int { Int(b[o]) | Int(b[o + 1]) << 8 | Int(b[o + 2]) << 16 | Int(b[o + 3]) << 24 }
        let vc = u32(4), ic = u32(8), jl = u32(12)
        let vStart = 16, vLen = vc * 32, iStart = vStart + vLen, iLen = ic * 2
        let jStart = iStart + iLen + (iLen % 4 == 0 ? 0 : 4 - iLen % 4)
        guard jStart + jl <= b.count else { failed.insert(i); return nil }
        let vdata = Data(b[vStart..<(vStart + vLen)])
        let pos = SCNGeometrySource(data: vdata, semantic: .vertex, vectorCount: vc, usesFloatComponents: true,
                                    componentsPerVector: 3, bytesPerComponent: 4, dataOffset: 0, dataStride: 32)
        let nor = SCNGeometrySource(data: vdata, semantic: .normal, vectorCount: vc, usesFloatComponents: true,
                                    componentsPerVector: 3, bytesPerComponent: 4, dataOffset: 12, dataStride: 32)
        let uv = SCNGeometrySource(data: vdata, semantic: .texcoord, vectorCount: vc, usesFloatComponents: true,
                                   componentsPerVector: 2, bytesPerComponent: 4, dataOffset: 24, dataStride: 32)
        let el = SCNGeometryElement(data: Data(b[iStart..<(iStart + iLen)]), primitiveType: .triangles, primitiveCount: ic / 3, bytesPerIndex: 2)
        let g = SCNGeometry(sources: [pos, nor, uv], elements: [el])
        let m = SCNMaterial(); m.lightingModel = .lambert
        m.diffuse.contents = UIImage(data: Data(b[jStart..<(jStart + jl)]))
        g.materials = [m]
        cache[i] = g
        return g
    }
}

func lambert(_ hex: Int) -> SCNMaterial {
    let m = SCNMaterial(); m.lightingModel = .lambert; m.diffuse.contents = uiColor(hex); return m
}

func boxPart(_ parent: SCNNode, _ cx: Float, _ cy: Float, _ cz: Float, _ sx: Float, _ sy: Float, _ sz: Float, _ hex: Int) {
    let b = SCNBox(width: CGFloat(sx), height: CGFloat(sy), length: CGFloat(sz), chamferRadius: 0)
    b.firstMaterial = lambert(hex)
    let n = SCNNode(geometry: b); n.position = SCNVector3(cx, cy, cz)
    parent.addChildNode(n)
}

/// يبني مجسم السلاح من تعريفه (نفس أشكال الأندرويد). +Z = الفوهة.
func weaponNode(_ w: Weapon) -> SCNNode {
    let root = SCNNode()
    for part in w.parts {
        switch part {
        case let .box(cx, cy, cz, sx, sy, sz, hex):
            boxPart(root, cx, cy, cz, sx, sy, sz, hex)
        case let .cylZ(bx, by, bz, r, h, hex, r2):
            let g: SCNGeometry
            if abs(r2 - r) > 0.0001 { let c = SCNCone(topRadius: CGFloat(r2), bottomRadius: CGFloat(r), height: CGFloat(h)); c.radialSegmentCount = 8; g = c }
            else { let c = SCNCylinder(radius: CGFloat(r), height: CGFloat(h)); c.radialSegmentCount = 8; g = c }
            g.firstMaterial = lambert(hex)
            let n = SCNNode(geometry: g)
            n.eulerAngles = SCNVector3(Float.pi / 2, 0, 0)          // محور Y للأسطوانة ← محور Z
            n.position = SCNVector3(bx, by, bz + h / 2)
            root.addChildNode(n)
        case let .sphere(cx, cy, cz, r, hex):
            let sp = SCNSphere(radius: CGFloat(r)); sp.segmentCount = 8
            sp.firstMaterial = lambert(hex)
            let n = SCNNode(geometry: sp); n.position = SCNVector3(cx, cy, cz)
            root.addChildNode(n)
        }
    }
    return root
}

func glowMaterial(_ c: UIColor) -> SCNMaterial {
    let m = SCNMaterial()
    m.diffuse.contents = UIColor.black; m.emission.contents = c; m.lightingModel = .constant
    m.blendMode = .add; m.writesToDepthBuffer = false; m.isDoubleSided = true
    return m
}

func glowTorus(_ r: CGFloat, _ pipe: CGFloat, _ c: UIColor) -> SCNTorus {
    let t = SCNTorus(ringRadius: r, pipeRadius: pipe); t.ringSegmentCount = 28; t.pipeSegmentCount = 5
    t.firstMaterial = glowMaterial(c)
    return t
}

/// روبوت كبسولة لو-بولي كرتوني: راس + فايزر + مسدس + جسم يطفو.
final class AvatarNode {
    let root = SCNNode()
    let ring: SCNNode
    private let team = SCNMaterial()
    private var color: UIColor

    let isCharacter: Bool
    private let pivot = SCNNode()
    private var charMat: SCNMaterial?
    private var height: Float = 1.75, headY: Float = 1.6, zombie = false

    convenience init(color: UIColor) { self.init(color: color, model: -1, zombie: false) }

    init(color: UIColor, model: Int, zombie z: Bool) {
        self.color = color
        ring = SCNNode(geometry: glowTorus(0.35, 0.012, color))
        if model >= 0, let geo = CharModels.geometry(model) {
            isCharacter = true
            zombie = z
            height = z ? Rules.zombieH : Rules.personH
            headY = z ? Rules.zombieHead : Rules.personHead
            let g = geo.copy() as! SCNGeometry
            let m = (geo.firstMaterial?.copy() as? SCNMaterial) ?? SCNMaterial()
            g.materials = [m]; charMat = m
            let body = SCNNode(geometry: g)
            body.scale = SCNVector3(height, height, height)
            pivot.addChildNode(body)
            root.addChildNode(pivot)
            gun.position = SCNVector3(Game.botGun.x, Game.botGun.y, Game.botGun.z)
            gun.scale = SCNVector3(Game.gunScale, Game.gunScale, Game.gunScale)
            root.addChildNode(gun)
            return
        }
        isCharacter = false
        team.lightingModel = .lambert; team.diffuse.contents = color
        func mat(_ c: UIColor) -> SCNMaterial { let m = SCNMaterial(); m.lightingModel = .lambert; m.diffuse.contents = c; return m }
        func add(_ g: SCNGeometry, _ m: SCNMaterial, _ p: SCNVector3) { g.firstMaterial = m; let n = SCNNode(geometry: g); n.position = p; root.addChildNode(n) }
        let head = SCNSphere(radius: 0.2); head.segmentCount = 10
        add(head, team, SCNVector3(0, 0, 0))
        let body = SCNCapsule(capRadius: 0.27, height: 0.85); body.radialSegmentCount = 8; body.heightSegmentCount = 1; body.capSegmentCount = 4
        add(body, team, SCNVector3(0, -0.69, 0))
        add(SCNBox(width: 0.3, height: 0.11, length: 0.08, chamferRadius: 0.03), mat(UIColor(red: 0.12, green: 0.13, blue: 0.25, alpha: 1)), SCNVector3(0, 0.02, 0.165))
        add(SCNBox(width: 0.06, height: 0.025, length: 0.01, chamferRadius: 0), glowMaterial(UIColor(red: 0.5, green: 0.9, blue: 1, alpha: 1)), SCNVector3(0.07, 0.035, 0.21))
        let belt = SCNCylinder(radius: 0.285, height: 0.07); belt.radialSegmentCount = 8
        add(belt, mat(UIColor(red: 0.16, green: 0.18, blue: 0.29, alpha: 1)), SCNVector3(0, -0.69, 0))
        let ant = SCNCylinder(radius: 0.012, height: 0.18); ant.radialSegmentCount = 5
        add(ant, mat(.darkGray), SCNVector3(-0.08, 0.26, 0))
        let ball = SCNSphere(radius: 0.045); ball.segmentCount = 6
        add(ball, team, SCNVector3(-0.08, 0.37, 0))
    }

    func setColor(_ c: UIColor) {
        guard c != color else { return }
        color = c; team.diffuse.contents = c
        ring.geometry?.firstMaterial?.emission.contents = c
    }

    private let gun = SCNNode()
    private var gunId = -2

    /// مشية + ميلان (الزومبي) + سقوط عند الإقصاء.
    func animate(t: Float, walk: Float, seed: Float, floorOffset: Float, fall: Float, sink: Float) {
        let bob = abs(sinf(t * (zombie ? 5 : 8) + seed)) * 0.035 * walk
        let sway = sinf(t * (zombie ? 2.5 : 4) + seed) * (zombie ? 6 : 3) * (0.4 + walk) * Float.pi / 180
        let lean = (zombie ? 9 : 2 * walk) * Float.pi / 180
        pivot.position = SCNVector3(0, floorOffset + bob - sink, 0)
        pivot.eulerAngles = SCNVector3(lean - fall * 88 * Float.pi / 180, 0, sway)
        gun.isHidden = fall > 0 || zombie
    }

    func setWeapon(_ id: Int) {
        guard id != gunId else { return }
        gunId = id
        if gun.parent == nil {
            gun.position = SCNVector3(Game.gunOffset.x, Game.gunOffset.y, Game.gunOffset.z)
            gun.scale = SCNVector3(Game.gunScale, Game.gunScale, Game.gunScale)
            root.addChildNode(gun)
        }
        gun.childNodes.forEach { $0.removeFromParentNode() }
        if let w = Weapons.of(id) { gun.addChildNode(weaponNode(w)) }
    }

    func setFlash(_ f: Float) {
        if let m = charMat { m.emission.contents = UIColor(white: CGFloat(f * 0.6), alpha: 1) }
        else { team.emission.contents = UIColor(white: CGFloat(f), alpha: 1) }
    }
    func removeAll() { root.removeFromParentNode(); ring.removeFromParentNode() }
}

// ———————————————————————————— عناصر واجهة صغيرة

extension NSLayoutConstraint {
    func withPriority(_ p: UILayoutPriority) -> NSLayoutConstraint { priority = p; return self }
}

/// جويستك مثل ألعاب القتال: اسحب للحركة. يرجع (x يمين، y أمام) من -1 لـ 1.
final class Joystick: UIView {
    private let knob = UIView(), base = UIView()
    private let onMove: (Float, Float) -> Void
    init(_ onMove: @escaping (Float, Float) -> Void) {
        self.onMove = onMove
        super.init(frame: .zero)
        base.backgroundColor = UIColor(red: 0.05, green: 0.07, blue: 0.19, alpha: 0.3)
        base.layer.borderColor = GameViewController.cyan.withAlphaComponent(0.7).cgColor; base.layer.borderWidth = 3
        knob.backgroundColor = UIColor(white: 1, alpha: 0.9); knob.layer.borderColor = GameViewController.cyan.cgColor; knob.layer.borderWidth = 8
        base.isUserInteractionEnabled = false; knob.isUserInteractionEnabled = false
        addSubview(base); addSubview(knob)
    }
    required init?(coder: NSCoder) { fatalError() }
    private var radius: CGFloat { min(bounds.width, bounds.height) / 2 - 8 }
    override func layoutSubviews() {
        super.layoutSubviews()
        let r = radius
        base.frame = CGRect(x: bounds.midX - r, y: bounds.midY - r, width: r * 2, height: r * 2); base.layer.cornerRadius = r
        if knob.bounds.width == 0 { reset() }
    }
    private func reset() {
        let k = radius * 0.76
        knob.frame = CGRect(x: bounds.midX - k / 2, y: bounds.midY - k / 2, width: k, height: k); knob.layer.cornerRadius = k / 2
    }
    private func track(_ t: UITouch) {
        let p = t.location(in: self), r = radius
        var dx = p.x - bounds.midX, dy = p.y - bounds.midY
        let l = hypot(dx, dy); if l > r { dx *= r / l; dy *= r / l }
        knob.center = CGPoint(x: bounds.midX + dx, y: bounds.midY + dy)
        base.backgroundColor = GameViewController.cyan.withAlphaComponent(0.33)
        onMove(Float(dx / r), Float(-dy / r))
    }
    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) { if let t = touches.first { track(t) } }
    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) { if let t = touches.first { track(t) } }
    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) { end() }
    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) { end() }
    private func end() {
        reset(); base.backgroundColor = UIColor(red: 0.05, green: 0.07, blue: 0.19, alpha: 0.3); onMove(0, 0)
    }
}

/// منظر شفاف للّمس: يمرر اللمسة للي تحته إذا ما كانت على زر أو بطاقة.
final class PassView: UIView {
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        let v = super.hitTest(point, with: event)
        return v === self ? nil : v
    }
}

final class NameTag: UIView {
    private let name = UILabel(), track = UIView(), fill = UIView()
    init() {
        super.init(frame: CGRect(x: 0, y: 0, width: 160, height: 44))
        isUserInteractionEnabled = false
        name.frame = CGRect(x: 0, y: 0, width: 160, height: 24); name.textAlignment = .center
        name.font = .systemFont(ofSize: 17, weight: .heavy)
        name.layer.shadowColor = UIColor.black.cgColor; name.layer.shadowRadius = 3; name.layer.shadowOpacity = 1; name.layer.shadowOffset = .zero
        track.frame = CGRect(x: 50, y: 28, width: 60, height: 7); track.backgroundColor = UIColor(red: 0.04, green: 0.05, blue: 0.16, alpha: 0.8); track.layer.cornerRadius = 3.5
        fill.layer.cornerRadius = 3.5
        addSubview(name); addSubview(track); track.addSubview(fill)
    }
    required init?(coder: NSCoder) { fatalError() }
    func update(name n: String, color: UIColor, hp: Float) {
        name.text = n; name.textColor = color
        track.isHidden = hp < 0
        let f = CGFloat(clamp01(hp))
        fill.frame = CGRect(x: 0, y: 0, width: 60 * f, height: 7)
        fill.backgroundColor = f > 0.5 ? GameViewController.lime : (f > 0.25 ? GameViewController.yellow : GameViewController.red)
    }
}

final class Crosshair: UIView {
    private var pulse: CGFloat = 0, mark: CGFloat = 0
    private var link: CADisplayLink?
    override init(frame: CGRect) { super.init(frame: frame); backgroundColor = .clear; isOpaque = false; startLink() }
    required init?(coder: NSCoder) { fatalError() }
    private func startLink() { link = CADisplayLink(target: self, selector: #selector(step)); link?.add(to: .main, forMode: .common) }
    @objc private func step() { if pulse > 0 || mark > 0 { pulse = max(0, pulse - 0.08); mark = max(0, mark - 0.05); setNeedsDisplay() } }
    func hit(kill: Bool) { pulse = 1; mark = kill ? 1.6 : 1; setNeedsDisplay() }
    override func draw(_ rect: CGRect) {
        guard let c = UIGraphicsGetCurrentContext() else { return }
        let cx = bounds.midX, cy = bounds.midY, r = 22 * (1 + pulse * 0.35)
        c.setLineWidth(3)
        c.setStrokeColor((pulse > 0.05 ? GameViewController.red : UIColor(white: 1, alpha: 0.9)).cgColor)
        c.strokeEllipse(in: CGRect(x: cx - r, y: cy - r, width: r * 2, height: r * 2))
        c.setFillColor(GameViewController.magenta.cgColor)
        c.fillEllipse(in: CGRect(x: cx - 4, y: cy - 4, width: 8, height: 8))
        if mark > 0 {
            c.setStrokeColor(UIColor(white: 1, alpha: min(1, mark)).cgColor); c.setLineWidth(4)
            for sx in [-1.0, 1.0] { for sy in [-1.0, 1.0] {
                c.move(to: CGPoint(x: cx + CGFloat(sx) * 21, y: cy + CGFloat(sy) * 21))
                c.addLine(to: CGPoint(x: cx + CGFloat(sx) * 31, y: cy + CGFloat(sy) * 31))
            } }
            c.strokePath()
        }
    }
}

/// رادار دائري: أنت بالمنتصف واتجاهك لفوك.
final class MiniMap: UIView {
    var game: (() -> Game?)?
    private var link: CADisplayLink?
    override init(frame: CGRect) {
        super.init(frame: frame); backgroundColor = .clear; isOpaque = false
        link = CADisplayLink(target: self, selector: #selector(redraw)); link?.preferredFramesPerSecond = 15; link?.add(to: .main, forMode: .common)
    }
    required init?(coder: NSCoder) { fatalError() }
    @objc private func redraw() { if !isHidden && window != nil { setNeedsDisplay() } }
    override func draw(_ rect: CGRect) {
        guard let c = UIGraphicsGetCurrentContext() else { return }
        let cx = bounds.midX, cy = bounds.midY, rad = min(cx, cy) - 4
        c.setFillColor(UIColor(red: 0.055, green: 0.07, blue: 0.19, alpha: 0.8).cgColor)
        c.fillEllipse(in: CGRect(x: cx - rad, y: cy - rad, width: rad * 2, height: rad * 2))
        c.setStrokeColor(GameViewController.cyan.withAlphaComponent(0.8).cgColor); c.setLineWidth(2.5)
        c.strokeEllipse(in: CGRect(x: cx - rad, y: cy - rad, width: rad * 2, height: rad * 2))
        c.setStrokeColor(GameViewController.cyan.withAlphaComponent(0.3).cgColor); c.setLineWidth(1.2)
        c.strokeEllipse(in: CGRect(x: cx - rad / 2, y: cy - rad / 2, width: rad, height: rad))
        if let g = game?(), g.anchored {
            let me = g.myShared, yaw = g.mySharedYaw
            func proj(_ s: V3) -> (CGPoint, Bool) {
                let rel = rotY(s - me, -yaw)
                var x = CGFloat(-rel.x / 10) * rad, y = CGFloat(-rel.z / 10) * rad
                let d = hypot(x, y), lim = rad - 6
                let clamped = d > lim
                if clamped { x *= lim / d; y *= lim / d }
                return (CGPoint(x: cx + x, y: cy + y), clamped)
            }
            let (o, _) = proj(V3())
            c.saveGState(); c.translateBy(x: o.x, y: o.y); c.rotate(by: .pi / 4)
            c.setFillColor(GameViewController.yellow.cgColor); c.fill(CGRect(x: -5, y: -5, width: 10, height: 10)); c.restoreGState()
            for it in g.items.values {
                let (ip, _) = proj(V3(it.x, 0, it.z))
                let ic = it.type == 0 ? GameViewController.yellow : (it.type == 1 ? GameViewController.lime : GameViewController.cyan)
                c.setFillColor(ic.cgColor); c.fill(CGRect(x: ip.x - 3.5, y: ip.y - 3.5, width: 7, height: 7))
            }
            if let sh = g.shop {
                let (sp, _) = proj(sh)
                c.setFillColor(GameViewController.yellow.cgColor)
                c.fill(CGRect(x: sp.x - 7, y: sp.y - 5, width: 14, height: 10))
            }
            for p in g.players.values where p.anchored {
                let (pt, cl) = proj(p.shared)
                let col = p.alive ? g.colorOf(p) : UIColor.gray
                c.setFillColor(col.withAlphaComponent(cl ? 0.6 : 1).cgColor)
                let r: CGFloat = cl ? 5 : 7.5
                c.fillEllipse(in: CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2))
            }
        }
        c.setFillColor(UIColor.white.cgColor)
        c.fillEllipse(in: CGRect(x: cx - 7, y: cy - 7, width: 14, height: 14))
        c.fill(CGRect(x: cx - 2, y: cy - 18, width: 4, height: 14))
    }
}
