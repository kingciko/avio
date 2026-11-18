"""Procedural depth-effect wallpapers for AVIO: each scene = background (sky, far
layers) + foreground with transparency (peaks, towers, clouds) that is drawn
over the clock. Output: <name>_bg.webp, <name>_fg.webp, <name>_preview.jpg."""
import sys, os
import numpy as np
from PIL import Image, ImageFilter

W, H = 2560, 1440
OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)


def rng(seed):
    return np.random.default_rng(seed)


def noise1d(r, n, octaves=6, base=6, persistence=0.5):
    """Smooth fractal 1D noise in [-1, 1] over n samples."""
    out = np.zeros(n, np.float32)
    amp, total = 1.0, 0.0
    freq = base
    for _ in range(octaves):
        pts = r.uniform(-1, 1, freq + 3)
        xs = np.linspace(0, freq, n)
        i = np.floor(xs).astype(int)
        t = xs - i
        t = t * t * (3 - 2 * t)
        out += amp * (pts[i] * (1 - t) + pts[i + 1] * t)
        total += amp
        amp *= persistence
        freq *= 2
    return out / total


def noise2d(r, w, h, scale=8, octaves=5):
    out = np.zeros((h, w), np.float32)
    amp, total = 1.0, 0.0
    for o in range(octaves):
        gw, gh = int(scale * 2 ** o * w / h) + 2, int(scale * 2 ** o) + 2
        g = r.uniform(-1, 1, (gh, gw)).astype(np.float32)
        img = Image.fromarray(((g + 1) * 127.5).astype(np.uint8)).resize((w, h), Image.BICUBIC)
        out += amp * (np.asarray(img, np.float32) / 127.5 - 1)
        total += amp
        amp *= 0.5
    return out / total


def gradient(stops):
    """Vertical gradient from [(pos, (r,g,b)), ...]."""
    pos = np.array([s[0] for s in stops], np.float32)
    cols = np.array([s[1] for s in stops], np.float32)
    t = yy[:, :1] / H
    out = np.zeros((H, 1, 3), np.float32)
    for c in range(3):
        out[:, 0, c] = np.interp(t[:, 0], pos, cols[:, c])
    return np.repeat(out, W, axis=1)


def glow(img, cx, cy, radius, color, strength):
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / radius
    a = np.exp(-d * d) * strength
    return img * (1 - a[..., None]) + np.array(color, np.float32) * a[..., None]


def smooth1d(a, sigma):
    k = np.arange(-int(sigma * 3), int(sigma * 3) + 1)
    g = np.exp(-(k / sigma) ** 2 / 2); g /= g.sum()
    return np.convolve(np.pad(a, len(k) // 2, mode='edge'), g, mode='valid')


_TEX = {}
def rock_texture(seed):
    if seed not in _TEX:
        _TEX[seed] = noise2d(rng(seed), W, H, 18, 5)
    return _TEX[seed]


def ridge_layer(ridge, color, light_color, shade=0.55, slope_k=6.0, haze=None, haze_amt=0.0, snow=None, tex_seed=99):
    """Colour + coverage of a mountain range below the ridge line ridge[x] (pixels).
    Light comes from the right: faces rising to the right are lit; smoothed so no streaks."""
    cover = np.clip(yy - ridge[None, :] + 0.5, 0, 1)
    slope = smooth1d(np.gradient(smooth1d(ridge, 6)), 30)
    lit_col = 0.5 + 0.5 * np.tanh(slope * slope_k / 3)
    depth_px = yy - ridge[None, :]
    # Light fades with depth below the ridge (faces are lit near the crest).
    fade = np.clip(1 - depth_px / (H * 0.30), 0, 1) ** 1.3
    tex = rock_texture(tex_seed)
    # Crest faces lit/shadowed, lower slopes even (no hard line through the whole mountain).
    lit = np.clip(0.5 + (lit_col[None, :] - 0.5) * fade + tex * 0.2, 0, 1)
    col = np.array(color, np.float32) * (1 - lit[..., None] * (1 - shade)) + np.array(light_color, np.float32) * (lit[..., None] * (1 - shade))
    col = col * (1 - np.clip(depth_px / (H * 0.5), 0, 1)[..., None] * 0.3)
    if snow is not None:
        snow_line, snow_col = snow
        height_ok = np.clip((snow_line - ridge[None, :]) / 80.0, 0, 1)
        limit = 70 + 140 * height_ok + tex * 90
        s = np.clip((limit - depth_px) / 25.0, 0, 1) * height_ok
        snow_c = np.array(snow_col, np.float32) * (0.72 + 0.28 * lit[..., None])
        col = col * (1 - s[..., None]) + snow_c * s[..., None]
    if haze is not None:
        col = col * (1 - haze_amt) + np.array(haze, np.float32) * haze_amt
    return col, cover


def over(base, col, cover):
    return base * (1 - cover[..., None]) + col * cover[..., None]


def peak_ridge(r, top, base, center=0.5, width=0.22, rough=0.05, n_peaks=1):
    """Natural ridge: a main peak at [center] reaching y=top (fraction), side peaks lower."""
    x = np.linspace(0, 1, W)
    prof = np.full(W, base, np.float32)
    offsets = [0.0] + [((k + 1) // 2) * (1 if k % 2 else -1) * width * 0.8 for k in range(1, n_peaks)]
    for k, off in enumerate(offsets):
        c = center + off + r.uniform(-0.03, 0.03)
        h = (base - top) * (1.0 if k == 0 else r.uniform(0.55, 0.8))
        wdt = width * r.uniform(0.8, 1.2)
        tent = np.clip(1 - np.abs(x - c) / wdt, 0, 1) ** 1.6
        prof = np.minimum(prof, base - h * tent)
    # Jagged rock: more detail high up, a little everywhere.
    jag = noise1d(r, W, 8, 10, 0.6)
    prof += jag * rough * (0.4 + 0.6 * (base - prof) / max(base - top, 1e-3))
    return prof * H


def save(name, bg, fg_col, fg_alpha):
    bg = np.clip(bg, 0, 255).astype(np.uint8)
    Image.fromarray(bg, 'RGB').save(f'{OUT}/{name}_bg.webp', quality=86, method=6)
    fg = np.dstack([np.clip(fg_col, 0, 255), np.clip(fg_alpha * 255, 0, 255)]).astype(np.uint8)
    Image.fromarray(fg, 'RGBA').save(f'{OUT}/{name}_fg.webp', quality=88, method=6)
    # Preview with a clock placeholder band between the layers.
    prev = bg.astype(np.float32)
    band = (np.abs(yy - H * 0.42) < H * 0.14) & (np.abs(xx - W / 2) < W * 0.2)
    prev[band] = prev[band] * 0.4 + 255 * 0.6
    prev = over(prev, fg_col, fg_alpha)
    Image.fromarray(np.clip(prev, 0, 255).astype(np.uint8)).resize((960, 540)).save(f'{OUT}/{name}_preview.jpg', quality=85)


def stars(r, img, count, max_y, bright=255):
    ys = r.integers(0, int(H * max_y), count)
    xs = r.integers(0, W, count)
    b = r.uniform(0.3, 1.0, count) ** 2 * bright
    for y, x, v in zip(ys, xs, b):
        img[y, x] = np.maximum(img[y, x], v)
        if v > bright * 0.7 and 0 < y < H - 1 and 0 < x < W - 1:
            img[y - 1:y + 2, x] = np.maximum(img[y - 1:y + 2, x], v * 0.5)
            img[y, x - 1:x + 2] = np.maximum(img[y, x - 1:x + 2], v * 0.5)
    return img


# ------------------------------------------------------------------ 1 Alpenglühen (sunset peaks)
def alps():
    r = rng(11)
    sky = gradient([(0, (38, 52, 104)), (0.35, (122, 104, 160)), (0.55, (238, 150, 120)), (0.68, (255, 196, 140)), (1, (255, 214, 170))])
    sky = glow(sky, W * 0.62, H * 0.62, 520, (255, 226, 170), 0.55)
    clouds = noise2d(r, W, H, 3, 5)
    c = np.clip((clouds - 0.15) * 2.2, 0, 1) * np.clip(1 - np.abs(yy / H - 0.3) / 0.2, 0, 1)
    sky = sky * (1 - c[..., None] * 0.35) + np.array((255, 190, 170), np.float32) * c[..., None] * 0.35
    bg = sky
    for i, (top, base, col, hz) in enumerate([(0.50, 0.66, (120, 110, 150), 0.55), (0.55, 0.72, (88, 82, 120), 0.35)]):
        rid = peak_ridge(rng(20 + i), top, base, 0.2 + 0.55 * i, 0.5, 0.06, 3)
        colr, cov = ridge_layer(rid, col, (230, 170, 160), haze=(200, 150, 160), haze_amt=hz, tex_seed=100 + i)
        bg = over(bg, colr, cov)
    # Foreground: big snowy massif reaching up to 0.40 at the centre.
    rid = peak_ridge(rng(31), 0.38, 0.84, 0.5, 0.30, 0.04, 3)
    fg_col, fg_a = ridge_layer(rid, (52, 46, 70), (250, 170, 140), shade=0.45, slope_k=9, snow=(H * 0.58, (255, 230, 222)))
    # Lake strip at the bottom with reflection colours.
    lake = (yy > H * 0.86)
    fg_col[lake] = fg_col[lake] * 0.3 + np.array((140, 110, 150), np.float32) * 0.7
    fg_a = np.maximum(fg_a, lake.astype(np.float32))
    save('alpen', bg, fg_col, fg_a)


# ------------------------------------------------------------------ 2 Mondnacht (night peaks, stars)
def night():
    r = rng(5)
    sky = gradient([(0, (6, 10, 28)), (0.5, (18, 30, 70)), (0.8, (40, 62, 110)), (1, (60, 80, 120))])
    sky = stars(r, sky, 2600, 0.7, 240)
    sky = glow(sky, W * 0.74, H * 0.2, 180, (220, 230, 255), 0.5)
    moon = np.sqrt((xx - W * 0.74) ** 2 + (yy - H * 0.2) ** 2) < 46
    sky[moon] = (240, 244, 255)
    aur = noise2d(rng(9), W, H, 2, 4)
    a = np.clip(aur * 1.6 + 0.2, 0, 1) * np.clip(1 - np.abs(yy / H - 0.32) / 0.16, 0, 1) * 0.45
    sky = sky * (1 - a[..., None]) + np.array((60, 220, 170), np.float32) * a[..., None]
    bg = sky
    rid = peak_ridge(rng(12), 0.52, 0.7, 0.3, 0.6, 0.06, 3)
    colr, cov = ridge_layer(rid, (28, 40, 70), (70, 90, 140), haze=(50, 70, 110), haze_amt=0.4)
    bg = over(bg, colr, cov)
    rid = peak_ridge(rng(13), 0.38, 0.86, 0.5, 0.28, 0.045, 3)
    fg_col, fg_a = ridge_layer(rid, (12, 18, 34), (120, 140, 190), shade=0.5, slope_k=8, snow=(H * 0.6, (200, 214, 240)))
    save('mondnacht', bg, fg_col, fg_a)


# ------------------------------------------------------------------ 3 Skyline (city at dusk)
def city():
    r = rng(21)
    sky = gradient([(0, (24, 30, 72)), (0.45, (92, 70, 140)), (0.7, (240, 130, 110)), (1, (255, 190, 130))])
    sky = glow(sky, W * 0.5, H * 0.78, 600, (255, 200, 140), 0.45)
    bg = sky.copy()

    def buildings(r, n, hmin, hmax, wmin, wmax, color, lit_prob, haze_amt, centre_boost=0.0):
        col = np.zeros((H, W, 3), np.float32)
        cov = np.zeros((H, W), np.float32)
        x = 0
        while x < W:
            w = int(r.integers(wmin, wmax))
            dist = abs((x + w / 2) / W - 0.5)
            hgt = r.uniform(hmin, hmax) + centre_boost * max(0, 0.22 - dist) / 0.22
            top = int(H * (1 - hgt))
            c = np.array(color, np.float32) * r.uniform(0.85, 1.15)
            col[top:, x:x + w] = c
            cov[top:, x:x + w] = 1
            # Antenna on the tallest towers.
            if hgt > hmax * 0.9:
                ax = x + w // 2
                col[top - 60:top, ax - 2:ax + 2] = c
                cov[top - 60:top, ax - 2:ax + 2] = 1
            # Windows.
            for wy in range(top + 14, H, 22):
                for wx in range(x + 8, x + w - 8, 16):
                    if r.random() < lit_prob:
                        col[wy:wy + 9, wx:wx + 7] = (255, 214, 140) if r.random() < 0.8 else (190, 220, 255)
            x += w + int(r.integers(0, 6))
        col = col * (1 - haze_amt) + np.array((150, 110, 150), np.float32) * haze_amt
        return col, cov

    c, v = buildings(rng(1), 0, 0.22, 0.42, 60, 140, (60, 50, 90), 0.08, 0.45)
    bg = over(bg, c, v)
    fg_col, fg_a = buildings(rng(2), 0, 0.18, 0.36, 90, 210, (22, 20, 38), 0.22, 0.0, centre_boost=0.30)
    # Water front.
    water = yy > H * 0.92
    fg_col[water] = (30, 26, 50)
    fg_a = np.maximum(fg_a, water.astype(np.float32))
    save('skyline', bg, fg_col, fg_a)


# ------------------------------------------------------------------ 4 Wolkenmeer (sea of clouds)
def clouds():
    r = rng(31)
    sky = gradient([(0, (40, 104, 190)), (0.5, (110, 170, 230)), (0.75, (200, 220, 245)), (1, (240, 240, 250))])
    sky = glow(sky, W * 0.3, H * 0.25, 260, (255, 250, 230), 0.6)
    bg = sky
    # Distant peaks poking out of the clouds.
    rid = peak_ridge(rng(32), 0.52, 0.66, 0.75, 0.25, 0.05, 2)
    colr, cov = ridge_layer(rid, (90, 110, 150), (220, 230, 245), haze=(170, 195, 230), haze_amt=0.45, snow=(H * 0.6, (245, 248, 255)))
    bg = over(bg, colr, cov)
    n = noise2d(rng(33), W, H, 4, 6)
    top = (0.44 + 0.10 * noise1d(rng(34), W, 6, 4, 0.55) + 0.06 * np.abs(np.linspace(-1, 1, W)) ** 1.5) * H
    edge = (yy - top[None, :]) / 70.0 + n * 1.4
    fg_a = np.clip(edge + 0.5, 0, 1)
    shade = np.clip((yy - top[None, :]) / (H * 0.4), 0, 1)
    fg_col = np.array((255, 255, 255), np.float32) * (1 - shade[..., None] * 0.35) + np.array((170, 185, 215), np.float32) * shade[..., None] * 0.35
    fg_col = fg_col - (n[..., None] * 18)
    save('wolkenmeer', bg, fg_col, fg_a)


# ------------------------------------------------------------------ 5 Düne (desert dusk)
def dunes():
    r = rng(41)
    sky = gradient([(0, (60, 70, 130)), (0.45, (210, 130, 120)), (0.62, (255, 180, 110)), (1, (255, 210, 150))])
    sky = glow(sky, W * 0.35, H * 0.6, 160, (255, 240, 200), 0.9)
    bg = sky
    for i, (top, base, col) in enumerate([(0.6, 0.68, (200, 120, 90)), (0.62, 0.74, (170, 96, 72))]):
        x = np.linspace(0, 1, W)
        rid = (base - (base - top) * (0.5 + 0.5 * np.sin(x * (3 + i) * np.pi + i))) * H + noise1d(rng(50 + i), W, 4, 3) * 20
        colr, cov = ridge_layer(rid, col, (255, 190, 130), haze=(230, 150, 120), haze_amt=0.3)
        bg = over(bg, colr, cov)
    x = np.linspace(0, 1, W)
    rid = (0.42 + 0.30 * (np.abs(x - 0.5) * 2) ** 1.4 + 0.02 * noise1d(rng(52), W, 4, 3)) * H
    fg_col, fg_a = ridge_layer(rid, (120, 60, 50), (255, 170, 110), shade=0.4, slope_k=14)
    save('duene', bg, fg_col, fg_a)


# ------------------------------------------------------------------ 6 Nebelwald (misty pines)
def forest():
    r = rng(61)
    sky = gradient([(0, (150, 175, 190)), (0.6, (205, 215, 215)), (1, (225, 228, 222))])
    bg = sky

    def pines(r, count, base_y, hmin, hmax, color, haze_amt, centre=0.0):
        col = np.zeros((H, W, 3), np.float32)
        cov = np.zeros((H, W), np.float32)
        xs = np.sort(r.uniform(-0.05, 1.05, count))
        for x0 in xs:
            h = r.uniform(hmin, hmax) + centre * max(0, 0.2 - abs(x0 - 0.5)) / 0.2
            cx, top, bottom = x0 * W, H * (base_y - h), H * 1.0
            half = (yy - top) * 0.20 * (1 + 0.15 * np.sin((yy - top) / 18))
            m = (yy >= top) & (np.abs(xx - cx) <= np.maximum(half, 3))
            cov = np.maximum(cov, m.astype(np.float32))
        col[:] = color
        col = col * (1 - haze_amt) + np.array((205, 215, 215), np.float32) * haze_amt
        cov = np.asarray(Image.fromarray((cov * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(0.8)), np.float32) / 255
        return col, cov

    for i, (n, hz, hmin, hmax) in enumerate([(60, 0.75, 0.18, 0.28), (45, 0.5, 0.22, 0.34)]):
        c, v = pines(rng(70 + i), n, 0.95, hmin, hmax, (40, 60, 55), hz)
        bg = over(bg, c, v)
    fog = np.clip(1 - np.abs(yy / H - 0.78) / 0.12, 0, 1) * 0.5
    bg = bg * (1 - fog[..., None]) + np.array((225, 230, 228), np.float32) * fog[..., None]
    fg_col, fg_a = pines(rng(80), 26, 1.0, 0.36, 0.48, (18, 30, 28), 0.05, centre=0.14)
    save('nebelwald', bg, fg_col, fg_a)


for f in (alps, night, city, clouds, dunes, forest):
    f()
    print('done', f.__name__)
