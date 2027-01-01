//! egui's triangles drawn by the CPU into a plain pixel buffer (shown with softbuffer): no OpenGL,
//! DirectX or Vulkan, so the window opens on any machine, a virtual one with no 3D driver included.

use egui::epaint::{ClippedPrimitive, Primitive, TextureId, Vertex};
use egui::{ImageData, TexturesDelta};
use std::collections::HashMap;

struct Texture {
    w: usize,
    h: usize,
    /// Premultiplied sRGBA.
    px: Vec<[u8; 4]>,
}

#[derive(Default)]
pub struct Raster {
    textures: HashMap<TextureId, Texture>,
}

impl Raster {
    pub fn set_textures(&mut self, delta: &TexturesDelta) {
        for (id, ds) in &delta.set {
            for d in ds {
                let ImageData::Color(img) = &d.image;
                let [w, h] = img.resolution();
                let px: Vec<[u8; 4]> = img.pixels().iter().map(|c| c.to_array()).collect();
                match d.pos {
                    None => {
                        self.textures.insert(*id, Texture { w, h, px });
                    }
                    Some([x0, y0]) => {
                        if let Some(t) = self.textures.get_mut(id) {
                            for y in 0..h {
                                for x in 0..w {
                                    if x0 + x < t.w && y0 + y < t.h {
                                        t.px[(y0 + y) * t.w + x0 + x] = px[y * w + x];
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pub fn free_textures(&mut self, delta: &TexturesDelta) {
        for id in &delta.free {
            self.textures.remove(id);
        }
    }

    /// Paints into `buf` (0x00RRGGBB, `w` by `h`), cleared to `clear` first.
    pub fn paint(&self, prims: &[ClippedPrimitive], ppp: f32, w: usize, h: usize, buf: &mut [u32], clear: u32) {
        buf.fill(clear);
        for p in prims {
            let Primitive::Mesh(mesh) = &p.primitive else { continue };
            let Some(tex) = self.textures.get(&mesh.texture_id) else { continue };
            let clip = [
                ((p.clip_rect.min.x * ppp).round().max(0.0) as i32),
                ((p.clip_rect.min.y * ppp).round().max(0.0) as i32),
                ((p.clip_rect.max.x * ppp).round().min(w as f32) as i32),
                ((p.clip_rect.max.y * ppp).round().min(h as f32) as i32),
            ];
            if clip[0] >= clip[2] || clip[1] >= clip[3] {
                continue;
            }
            for tri in mesh.indices.as_chunks::<3>().0 {
                let v = [&mesh.vertices[tri[0] as usize], &mesh.vertices[tri[1] as usize], &mesh.vertices[tri[2] as usize]];
                triangle(v, ppp, tex, clip, w, buf);
            }
        }
    }
}

fn triangle(v: [&Vertex; 3], ppp: f32, tex: &Texture, clip: [i32; 4], w: usize, buf: &mut [u32]) {
    let p: [(f32, f32); 3] =
        [(v[0].pos.x * ppp, v[0].pos.y * ppp), (v[1].pos.x * ppp, v[1].pos.y * ppp), (v[2].pos.x * ppp, v[2].pos.y * ppp)];
    let area = (p[1].0 - p[0].0) * (p[2].1 - p[0].1) - (p[1].1 - p[0].1) * (p[2].0 - p[0].0);
    if area.abs() < 1e-6 {
        return;
    }
    let min_x = (p.iter().map(|q| q.0).fold(f32::MAX, f32::min).floor() as i32).max(clip[0]);
    let max_x = (p.iter().map(|q| q.0).fold(f32::MIN, f32::max).ceil() as i32).min(clip[2]);
    let min_y = (p.iter().map(|q| q.1).fold(f32::MAX, f32::min).floor() as i32).max(clip[1]);
    let max_y = (p.iter().map(|q| q.1).fold(f32::MIN, f32::max).ceil() as i32).min(clip[3]);
    if min_x >= max_x || min_y >= max_y {
        return;
    }
    let inv = 1.0 / area;
    let col: [[f32; 4]; 3] = [rgba(v[0]), rgba(v[1]), rgba(v[2])];
    // One color and one texel for the whole triangle: most of a UI (rectangles, lines).
    let flat_color = col[0] == col[1] && col[1] == col[2];
    let (tw, th) = (tex.w as f32, tex.h as f32);
    let uv = [(v[0].uv.x * tw, v[0].uv.y * th), (v[1].uv.x * tw, v[1].uv.y * th), (v[2].uv.x * tw, v[2].uv.y * th)];
    let texel_at = |x: f32, y: f32| -> [f32; 4] {
        let xi = (x.floor() as i64).clamp(0, tex.w as i64 - 1) as usize;
        let yi = (y.floor() as i64).clamp(0, tex.h as i64 - 1) as usize;
        let t = tex.px[yi * tex.w + xi];
        [t[0] as f32, t[1] as f32, t[2] as f32, t[3] as f32]
    };
    let flat_uv = uv[0] == uv[1] && uv[1] == uv[2];
    let flat_texel = flat_uv.then(|| texel_at(uv[0].0, uv[0].1));
    let edge = |a: (f32, f32), b: (f32, f32), x: f32, y: f32| (b.0 - a.0) * (y - a.1) - (b.1 - a.1) * (x - a.0);
    for y in min_y..max_y {
        let py = y as f32 + 0.5;
        let row = y as usize * w;
        for x in min_x..max_x {
            let px = x as f32 + 0.5;
            let w0 = edge(p[1], p[2], px, py) * inv;
            let w1 = edge(p[2], p[0], px, py) * inv;
            let w2 = 1.0 - w0 - w1;
            if w0 < 0.0 || w1 < 0.0 || w2 < 0.0 {
                continue;
            }
            let c = if flat_color {
                col[0]
            } else {
                let mut c = [0.0; 4];
                for (i, ci) in c.iter_mut().enumerate() {
                    *ci = col[0][i] * w0 + col[1][i] * w1 + col[2][i] * w2;
                }
                c
            };
            let t = match flat_texel {
                Some(t) => t,
                None => texel_at(uv[0].0 * w0 + uv[1].0 * w1 + uv[2].0 * w2, uv[0].1 * w0 + uv[1].1 * w1 + uv[2].1 * w2),
            };
            // Both premultiplied: multiply, then "over" the opaque background.
            let a = c[3] * t[3] / 255.0;
            if a <= 0.0 {
                continue;
            }
            let (r, g, b) = (c[0] * t[0] / 255.0, c[1] * t[1] / 255.0, c[2] * t[2] / 255.0);
            let i = row + x as usize;
            let d = buf[i];
            let k = 1.0 - a / 255.0;
            let dr = ((d >> 16) & 0xff) as f32;
            let dg = ((d >> 8) & 0xff) as f32;
            let db = (d & 0xff) as f32;
            let nr = (r + dr * k).min(255.0) as u32;
            let ng = (g + dg * k).min(255.0) as u32;
            let nb = (b + db * k).min(255.0) as u32;
            buf[i] = (nr << 16) | (ng << 8) | nb;
        }
    }
}

fn rgba(v: &Vertex) -> [f32; 4] {
    let c = v.color.to_array();
    [c[0] as f32, c[1] as f32, c[2] as f32, c[3] as f32]
}
