package com.voyagersquare.klasik8.gl

import android.opengl.GLES20

/**
 * GLSL ES 1.00 shaders compatible across GLES 2.0 / 3.0 / 3.1 / 3.2 devices (including Xiaomi 17T Pro).
 *
 * Pass 1 (Capture): Transforms OES Camera2 SurfaceTexture into an upright center-cropped 2D FBO
 *                   texture, updated strictly at the selected 8mm film frame rate (e.g., 16/18 fps).
 * Pass 2 (Film):    Applies Regular 8mm optical softness, corner chromatic aberration, warm halation,
 *                   Kodachrome/Agfa/Tri-X color science derived from the 15 reference frames,
 *                   exposure flicker + breathing, stronger clumped 8mm grain, irregular organic
 *                   black dirt blotches, curved hair/lint fibers, drifting vertical scratches,
 *                   vignette, and authentic rounded / perforated Regular 8mm gate masks.
 */
object Classic8Shader {

    const val VERTEX_CAPTURE = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        uniform mat4 uTexMatrix;
        uniform vec2 uCropScale;
        uniform mat2 uExtraRot;
        varying vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vec2 centered = (aTexCoord - vec2(0.5)) * uCropScale;
            vec2 rotated = uExtraRot * centered;
            vec2 cropped = rotated + vec2(0.5);
            vec4 transformed = uTexMatrix * vec4(cropped, 0.0, 1.0);
            vTexCoord = transformed.xy;
        }
    """

    const val FRAGMENT_CAPTURE = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        uniform samplerExternalOES uCameraTex;
        varying vec2 vTexCoord;
        void main() {
            gl_FragColor = texture2D(uCameraTex, vTexCoord);
        }
    """

    const val VERTEX_FILM = """
        attribute vec4 aPosition;
        attribute vec2 aTexCoord;
        varying vec2 vUv;
        void main() {
            gl_Position = aPosition;
            vUv = aTexCoord;
        }
    """

    const val FRAGMENT_FILM = """
        precision highp float;

        uniform sampler2D uFrameTex;
        uniform vec2 uResolution;
        uniform int uStock;         // 0=KODA_50, 1=KODA_II, 2=AGFA_58, 3=TRI-X_8
        uniform int uGateFormat;    // 0=ROUNDED_4_3, 1=FULL_4_3, 2=SPROCKET_8MM, 3=WIDE_16_9

        uniform float uGrain;
        uniform float uWeaveStrength;
        uniform float uColorStrength;
        uniform float uSoftness;
        uniform float uVignette;

        uniform float uGrainSeed;
        uniform vec2 uWeaveOffset;
        uniform float uWeaveAngle;
        uniform float uExposureMul;
        uniform float uSprocketOffset;

        uniform vec4 uDirtBlobs[4];
        uniform vec4 uFibers[2];
        uniform vec4 uScratches[3];

        varying vec2 vUv;

        // --- Fast deterministic hashes & organic value noise ---
        float hash12(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = hash12(i);
            float b = hash12(i + vec2(1.0, 0.0));
            float c = hash12(i + vec2(0.0, 1.0));
            float d = hash12(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float luma(vec3 c) {
            return dot(c, vec3(0.2126, 0.7152, 0.0722));
        }

        // True photographic reversal-film S-curve with dense blacks & gentle highlight roll-off
        vec3 filmCurve(vec3 x, float contrast, float gamma, float highlightCeil) {
            x = clamp(x, 0.0, 1.0);
            // Apply reversal density gamma FIRST (keeps mids rich & deep instead of pastel!)
            vec3 d = pow(max(x, vec3(0.0001)), vec3(gamma));
            // Classic symmetric S-curve contrast
            vec3 s = d * d * (3.0 - 2.0 * d);
            vec3 c = mix(d, s, contrast);
            // Soft highlight ceiling (creamy ivory roll-off, no harsh digital white clip)
            c = c * highlightCeil;
            return clamp(c, 0.0, 1.0);
        }

        // Color matrix helper: keep skin tones natural peach while selectively enriching true Kodachrome primaries
        vec3 selectiveKodachrome(vec3 c, float redBoost, float blueBoost, float yellowBoost, float greenMute) {
            float y = luma(c);
            float r = c.r;
            float g = c.g;
            float b = c.b;

            // Gate redBoost away from peach/skin hues (where green sits moderately close to red)
            float redPurity = clamp((r - g * 1.32) * 3.0, 0.0, 1.0);
            float redWeight = redPurity * clamp((r - b) * 2.1, 0.0, 1.0);
            float blueWeight = clamp((b - max(r, g)) * 2.4, 0.0, 1.0);
            // Narrow yellowWeight so warm skin tones don't turn overly orange
            float yellowPurity = clamp((min(r, g) - b) * 2.6, 0.0, 1.0) * (1.0 - clamp((r - g) * 2.8, 0.0, 1.0));
            float greenWeight = clamp((g - max(r, b)) * 2.2, 0.0, 1.0);

            // Deep vermilion/crimson reds (matches 578, 603, 610, 619)
            vec3 redTarget = vec3(r * 1.12, g * 0.72, b * 0.62);
            c = mix(c, redTarget, redWeight * redBoost);

            // Velvety deep cobalt/royal blues (matches 580, 586, 599, 609, 610)
            vec3 blueTarget = vec3(r * 0.65, g * 0.84, b * 1.22);
            c = mix(c, blueTarget, blueWeight * blueBoost);

            // Rich honey-amber golden yellows (matches 580, 619, 621)
            vec3 yellowTarget = vec3(r * 1.06, g * 0.96, b * 0.66);
            c = mix(c, yellowTarget, yellowPurity * yellowBoost);

            // Muted warm olive-taupe greens/foliage (matches 612, 614, 621, 625)
            vec3 greenTarget = mix(vec3(y), c, 1.0 - greenMute);
            greenTarget += vec3(0.030, 0.008, -0.028) * greenWeight;
            c = mix(c, greenTarget, greenWeight * 0.78);

            return clamp(c, 0.0, 1.0);
        }

        // Apply authentic film stock color pipeline calibrated from the 15 uploaded 8mm frames
        vec3 applyFilmStock(vec3 src, int stock) {
            vec3 c = src;

            if (stock == 0) {
                // KODA 50 — Outdoor Daylight Kodachrome (578, 599, 603, 609, 610, 616, 619, 621, 625)
                float y = luma(c);
                // Mild base saturation before selective Kodachrome primaries
                c = mix(vec3(y), c, 0.90);
                c = vec3(
                    dot(c, vec3(1.06, 0.02, -0.03)),
                    dot(c, vec3(-0.02, 0.99, 0.02)),
                    dot(c, vec3(-0.03, -0.02, 1.03))
                );
                c = selectiveKodachrome(c, 0.82, 0.78, 0.74, 0.42);
                c = filmCurve(c, 0.50, 1.18, 0.93);

                float y2 = luma(c);
                float shMask = pow(clamp(1.0 - y2, 0.0, 1.0), 2.4);
                float midMask = clamp(1.0 - abs(y2 - 0.44) * 2.2, 0.0, 1.0);
                float hiMask = pow(clamp(y2, 0.0, 1.0), 2.0);

                // Subtle cool slate-blue shadows, warm amber-peach midtones, creamy ivory highlights
                c += vec3(-0.010, -0.004, 0.024) * shMask;
                c += vec3(0.032, 0.010, -0.022) * midMask;
                c = mix(c, c * vec3(0.99, 0.95, 0.87) + vec3(0.012, 0.007, -0.010), hiMask * 0.78);
                // Dense rich blacks
                c = c * 0.985 + vec3(0.008, 0.008, 0.014);
            } else if (stock == 1) {
                // KODA II — Indoor 1960s Kodachrome (580, 581, 586, 593)
                float y = luma(c);
                c = mix(vec3(y), c, 0.96);
                c = vec3(
                    dot(c, vec3(1.05, 0.01, -0.02)),
                    dot(c, vec3(-0.01, 0.98, 0.02)),
                    dot(c, vec3(-0.04, 0.00, 1.09))
                );
                c = selectiveKodachrome(c, 0.76, 0.96, 0.86, 0.34);
                c = filmCurve(c, 0.62, 1.24, 0.94);

                float y2 = luma(c);
                float shMask = pow(clamp(1.0 - y2, 0.0, 1.0), 2.5);
                float midMask = clamp(1.0 - abs(y2 - 0.46) * 2.1, 0.0, 1.0);
                float hiMask = pow(clamp(y2, 0.0, 1.0), 2.0);

                // Signature cool cobalt-slate shadows seen in 580/586/593 + warm skin tones + cream ceiling
                c += vec3(-0.014, 0.002, 0.058) * shMask;
                c += vec3(0.036, 0.012, -0.024) * midMask;
                c = mix(c, c * vec3(1.0, 0.96, 0.88) + vec3(0.008, 0.005, -0.006), hiMask * 0.78);
                c = c * 0.99 + vec3(0.006, 0.008, 0.016);
            } else if (stock == 2) {
                // AGFA 58 — Aged archival 8mm reel (612, 614, 625)
                float y = luma(c);
                c = mix(vec3(y), c, 0.72);
                c = vec3(
                    dot(c, vec3(1.02, 0.04, 0.00)),
                    dot(c, vec3(0.01, 0.99, 0.02)),
                    dot(c, vec3(-0.03, 0.04, 0.93))
                );
                c = selectiveKodachrome(c, 0.56, 0.62, 0.66, 0.48);
                c = filmCurve(c, 0.34, 1.10, 0.88);

                float y2 = luma(c);
                float shMask = pow(clamp(1.0 - y2, 0.0, 1.0), 2.0);
                float hiMask = pow(clamp(y2, 0.0, 1.0), 1.6);

                // Faded cyan/magenta leaving golden ivory highlights & lifted dusty teal-blue shadows
                c += vec3(-0.006, 0.016, 0.042) * shMask;
                c += vec3(0.036, 0.022, -0.036) * hiMask;
                c = c * 0.90 + vec3(0.034, 0.034, 0.040);
            } else {
                // TRI-X 8 — Classic 200 ASA B&W Reversal 8mm
                float y = dot(c, vec3(0.32, 0.56, 0.12));
                vec3 bw = filmCurve(vec3(y), 0.72, 1.24, 0.92);
                // Faint warm silver-gelatin paper tint with rich deep blacks
                c = bw * vec3(1.01, 0.995, 0.955) * 0.96 + vec3(0.014, 0.013, 0.011);
            }

            return clamp(c, 0.0, 1.0);
        }

        // Irregular organic multi-lobe black dust/dirt blotch (never a plain circle!)
        float irregularBlob(vec2 uv, vec2 pos, float radius, float seed, float aspect) {
            if (seed < 0.0 || radius <= 0.0) return 0.0;
            vec2 d = uv - pos;
            d.x *= aspect;
            float dist = length(d);
            if (dist > radius * 2.2) return 0.0;

            float ang = atan(d.y, d.x);
            float warp = 1.0
                + 0.34 * sin(ang * 2.0 + seed * 3.1)
                + 0.25 * sin(ang * 3.0 - seed * 5.7)
                + 0.18 * cos(ang * 5.0 + seed * 1.9);
            float stretch = 0.72 + 0.56 * fract(seed * 0.371);
            vec2 rotD = vec2(
                d.x * cos(seed) - d.y * sin(seed),
                (d.x * sin(seed) + d.y * cos(seed)) * stretch
            );
            float ed = length(rotD);
            float rMod = radius * warp;
            return 1.0 - smoothstep(rMod * 0.62, rMod * 1.08, ed);
        }

        // Curved organic lint/hair fiber (matches Screenshot 619)
        float curvedFiber(vec2 uv, vec2 pos, float angle, float len, float aspect) {
            if (len <= 0.0) return 0.0;
            vec2 d = uv - pos;
            d.x *= aspect;
            float ca = cos(angle);
            float sa = sin(angle);
            vec2 local = vec2(d.x * ca - d.y * sa, d.x * sa + d.y * ca);
            if (abs(local.x) > len * 1.1 || abs(local.y) > len * 0.9) return 0.0;

            float t = clamp(local.x / len, -0.5, 0.5);
            float bend = sin(t * 6.8) * len * 0.16 + t * t * len * 0.28;
            float distToCurve = abs(local.y - bend);
            float endFade = 1.0 - smoothstep(len * 0.38, len * 0.52, abs(local.x));
            return (1.0 - smoothstep(0.0010, 0.0028, distToCurve)) * endFade;
        }

        // Signed distance to rounded rectangle
        float roundedBoxSDF(vec2 p, vec2 b, float r) {
            vec2 q = abs(p) - b + vec2(r);
            return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r;
        }

        void main() {
            float aspect = uResolution.x / max(uResolution.y, 1.0);
            vec2 center = vec2(0.5);

            // Overscan so gate weave never exposes blank outside edges
            float overscan = 1.035 + uWeaveStrength * 0.048;

            // Rotate + translate UV around frame center for authentic mechanical gate weave
            vec2 p = vUv - center;
            float cw = cos(uWeaveAngle);
            float sw = sin(uWeaveAngle);
            vec2 rotP = vec2(p.x * cw - p.y * sw, p.x * sw + p.y * cw);
            vec2 filmUv = rotP / overscan + center + uWeaveOffset;

            // Adjust image UV if sprocket film strip border occupies left side
            float stripWidth = (uGateFormat == 2) ? 0.115 : 0.0;
            vec2 texUv = filmUv;
            if (uGateFormat == 2) {
                texUv.x = (filmUv.x - stripWidth) / (1.0 - stripWidth);
            }
            vec2 safeUv = clamp(texUv, vec2(0.002), vec2(0.998));

            // --- Vintage glass -> Dreamy uncoated plastic lens effect ---
            //   0%      -> razor sharp
            //   24%     -> default subtle vintage glass (crisp center, soft corners, zero distortion)
            //   50-80%  -> progressively softer retro lens (more detail revealed as slider lowers)
            //   85-100% -> authentic cheap plastic meniscus lens: heavy dreamy center+edge blur,
            //              subtle barrel curve, red/blue radial dispersion, milky highlight veiling glare
            float s = clamp(uSoftness, 0.0, 1.0);
            float plastic = smoothstep(0.55, 1.0, s);
            float plasticStrong = plastic * plastic;
            float blurCurve = s * s * 0.65 + s * 0.35;

            vec2 centeredUv = safeUv - center;
            float rSq = dot(centeredUv, centeredUv);
            // Subtle barrel distortion characteristic of cheap curved plastic meniscus lenses
            vec2 lensUv = center + centeredUv * (1.0 + plasticStrong * 0.14 * rSq);
            vec2 baseUv = clamp(lensUv, vec2(0.002), vec2(0.998));

            float edgeDist = length((vUv - center) * vec2(1.0, 1.0 / max(aspect, 0.6)));
            float edgeSq = edgeDist * edgeDist;
            vec2 texel = vec2(1.0) / max(uResolution, vec2(1.0));
            vec2 caDir = normalize(vUv - center + vec2(0.00001));
            // Mild CA below 60%, unmistakable plastic-lens color fringing at 80–100%
            float caAmt = s * edgeSq * (0.0034 + plasticStrong * 0.0145);

            float rCh = texture2D(uFrameTex, clamp(baseUv + caDir * caAmt, vec2(0.001), vec2(0.999))).r;
            float gCh = texture2D(uFrameTex, baseUv).g;
            float bCh = texture2D(uFrameTex, clamp(baseUv - caDir * caAmt, vec2(0.001), vec2(0.999))).b;
            vec3 sharp = vec3(rCh, gCh, bCh);

            // 13-tap overlapping Gaussian disc — pushes strongly outward toward corners at plastic max
            float resScale = clamp(min(uResolution.x, uResolution.y) / 720.0, 0.85, 1.65);
            float centerGain = 0.20 + blurCurve * 2.55 + plasticStrong * 2.65;
            float edgeGain = edgeDist * (0.90 + plasticStrong * 2.45);
            float r1 = (0.40 + edgeGain) * centerGain * resScale;
            float r2 = r1 * 1.48;
            float r3 = r1 * 2.18;

            // Extra subtle radial smear vector (plastic lens spherical aberration at edges)
            vec2 smear = caDir * (plasticStrong * edgeSq * 7.5 * resScale) * texel;

            vec3 blur = sharp * 0.14
                + (
                    texture2D(uFrameTex, clamp(baseUv + vec2( r1, 0.0) * texel + smear, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(-r1, 0.0) * texel - smear, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(0.0,  r1) * texel + smear * 0.5, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(0.0, -r1) * texel - smear * 0.5, vec2(0.001), vec2(0.999))).rgb
                ) * 0.095
                + (
                    texture2D(uFrameTex, clamp(baseUv + vec2( r2,  r2) * texel + smear * 0.7, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(-r2,  r2) * texel - smear * 0.3, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2( r2, -r2) * texel + smear * 0.3, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(-r2, -r2) * texel - smear * 0.7, vec2(0.001), vec2(0.999))).rgb
                ) * 0.075
                + (
                    texture2D(uFrameTex, clamp(baseUv + vec2( r3, 0.0) * texel + smear * 1.1, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(-r3, 0.0) * texel - smear * 1.1, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(0.0,  r3) * texel + smear * 0.6, vec2(0.001), vec2(0.999))).rgb +
                    texture2D(uFrameTex, clamp(baseUv + vec2(0.0, -r3) * texel - smear * 0.6, vec2(0.001), vec2(0.999))).rgb
                ) * 0.045;

            float softMix = clamp(s * (0.16 + edgeDist * 0.24) + pow(max(s, 0.0001), 2.1) * 0.68, 0.0, 0.96);
            vec3 col = mix(sharp, blur, softMix);

            // Warm red-amber film halation + milky uncoated plastic lens veiling glare at max
            float hRad = max(r3 * 1.15, 2.4);
            vec3 wideBlur = (
                texture2D(uFrameTex, clamp(baseUv + vec2( hRad * texel.x, 0.0), vec2(0.001), vec2(0.999))).rgb +
                texture2D(uFrameTex, clamp(baseUv + vec2(-hRad * texel.x, 0.0), vec2(0.001), vec2(0.999))).rgb +
                texture2D(uFrameTex, clamp(baseUv + vec2(0.0,  hRad * texel.y), vec2(0.001), vec2(0.999))).rgb +
                texture2D(uFrameTex, clamp(baseUv + vec2(0.0, -hRad * texel.y), vec2(0.001), vec2(0.999))).rgb
            ) * 0.25;
            float halMask = smoothstep(0.68, 0.99, luma(wideBlur));
            col += vec3(0.24, 0.075, 0.020) * halMask * (s * 0.52);
            // Dreamy milky highlight bloom typical of uncoated plastic toy camera lenses
            float veil = smoothstep(0.45, 0.95, luma(wideBlur)) * plasticStrong * 0.22;
            col = mix(col, wideBlur * vec3(1.02, 0.99, 0.93) + vec3(0.06, 0.05, 0.04), clamp(veil, 0.0, 0.35));
            // Gentle corner falloff characteristic of plastic meniscus optics
            col *= (1.0 - smoothstep(0.28, 0.90, edgeDist) * (plasticStrong * 0.28));

            // Apply exposure flicker + 1–2s breathing wave (in linear-ish space before film curve!)
            col = clamp(col * uExposureMul, 0.0, 1.0);

            // Apply film stock color grading
            vec3 graded = applyFilmStock(col, uStock);
            col = mix(col, graded, uColorStrength);

            // --- Coarser clumped Regular 8mm film grain (stronger in midtones) ---
            if (uGrain > 0.01) {
                vec2 gCoord = safeUv * uResolution;
                // Slightly coarser clumps than Super 8 (~1.8–2.8px clumps)
                vec2 seedShift = vec2(uGrainSeed * 1.37, uGrainSeed * 0.91);
                float fine = valueNoise(gCoord * 0.52 + seedShift) - 0.5;
                float clump = valueNoise(gCoord * 0.24 + seedShift * 1.7 + vec2(17.3, 9.1)) - 0.5;
                float grainLuma = fine * 0.58 + clump * 0.72;

                // Subtle organic color dye-cloud grain (disabled for Tri-X B&W)
                float chromaFactor = (uStock == 3) ? 0.0 : 0.24;
                vec3 grainColor = vec3(
                    grainLuma + (hash12(gCoord * 0.35 + seedShift + vec2(1.7, 5.3)) - 0.5) * chromaFactor,
                    grainLuma + (hash12(gCoord * 0.35 + seedShift + vec2(8.1, 2.9)) - 0.5) * chromaFactor,
                    grainLuma + (hash12(gCoord * 0.35 + seedShift + vec2(4.4, 9.7)) - 0.5) * chromaFactor
                );

                float y = luma(col);
                // Real film grain peaks in midtones and falls off gently in deep shadows & clipped whites
                float grainResponse = 0.35 + 1.05 * (1.0 - abs(y - 0.45) * 1.65);
                grainResponse = clamp(grainResponse, 0.25, 1.35);
                col = clamp(col + grainColor * (uGrain * 0.20 * grainResponse), 0.0, 1.0);
            }

            // --- Sporadic irregular black dirt blotches ---
            float dirtMask = 0.0;
            for (int i = 0; i < 4; i++) {
                vec4 b = uDirtBlobs[i];
                dirtMask = max(dirtMask, irregularBlob(vUv, b.xy, b.z, b.w, aspect));
            }
            for (int i = 0; i < 2; i++) {
                vec4 f = uFibers[i];
                dirtMask = max(dirtMask, curvedFiber(vUv, f.xy, f.z, f.w, aspect));
            }
            // Faint warm-dark film ink black rather than flat #000 digital cutout
            col = mix(col, vec3(0.025, 0.020, 0.018), clamp(dirtMask * 0.94, 0.0, 0.94));

            // --- Drifting vertical film scratches (emulsion dark & base pale) ---
            for (int i = 0; i < 3; i++) {
                vec4 sc = uScratches[i];
                if (sc.x >= 0.0 && sc.y > 0.0) {
                    float wobble = sin(vUv.y * 26.0 + sc.w) * 0.00055 + sin(vUv.y * 9.0 - sc.w * 0.7) * 0.00065;
                    float dx = abs(vUv.x - (sc.x + wobble));
                    float line = 1.0 - smoothstep(sc.y * 0.35, sc.y * 1.15, dx);
                    float dash = smoothstep(0.18, 0.55, valueNoise(vec2(sc.w * 2.1, vUv.y * 7.5)));
                    float intensity = line * abs(sc.z) * (0.45 + 0.55 * dash);
                    if (sc.z > 0.0) {
                        // Dark emulsion scratch (like Screenshot 614)
                        col = mix(col, vec3(0.03, 0.025, 0.022), clamp(intensity, 0.0, 0.88));
                    } else {
                        // Faint pale base scratch
                        col = mix(col, vec3(0.88, 0.84, 0.76), clamp(intensity * 0.65, 0.0, 0.65));
                    }
                }
            }

            // --- Natural vintage lens vignette ---
            float vigDist = length((vUv - center) * vec2(1.05, 1.02));
            float vig = 1.0 - smoothstep(0.38, 0.92, vigDist) * (uVignette * 0.78);
            col *= vig;

            // --- Classic Regular 8mm Gate Frame Masks (aspect-corrected circular corners) ---
            vec3 gateBlack = vec3(0.014, 0.012, 0.010);
            if (uGateFormat == 0 || uGateFormat == 4) {
                // ROUNDED_4_3 and SQUARE_1_1 — Authentic circular rounded film gate corners
                vec2 gatePos = (vUv - center + uWeaveOffset * 0.25) * vec2(aspect, 1.0);
                float dGate = roundedBoxSDF(gatePos, vec2(0.492 * aspect, 0.492), 0.048);
                float mask = 1.0 - smoothstep(-0.004, 0.012, dGate);
                col = mix(gateBlack, col, mask);
            } else if (uGateFormat == 1) {
                // FULL_4_3 — Subtle soft gate edge
                vec2 gatePos = (vUv - center + uWeaveOffset * 0.20) * vec2(aspect, 1.0);
                float dGate = roundedBoxSDF(gatePos, vec2(0.498 * aspect, 0.498), 0.014);
                float mask = 1.0 - smoothstep(-0.002, 0.008, dGate);
                col = mix(gateBlack, col, mask);
            } else if (uGateFormat == 2) {
                // SPROCKET_8MM — Authentic Regular 8mm strip with LARGER square-ish perforations
                if (vUv.x < stripWidth) {
                    // Black film base edge
                    vec3 strip = vec3(0.032, 0.028, 0.025);
                    // Repeat 3 large nearly-square Regular 8mm sprocket holes vertically
                    float cellY = fract((vUv.y + uSprocketOffset) * 2.95) - 0.5;
                    float cellX = (vUv.x - stripWidth * 0.48) / stripWidth;
                    float holeD = roundedBoxSDF(vec2(cellX, cellY), vec2(0.28, 0.24), 0.08);
                    float holeMask = 1.0 - smoothstep(-0.02, 0.035, holeD);
                    // Warm projector backlight shining through the perforation holes!
                    vec3 holeGlow = vec3(0.95, 0.90, 0.80) * (0.90 + 0.10 * uExposureMul);
                    col = mix(strip, holeGlow, holeMask);
                    // Soft inner gate lip
                    float lip = smoothstep(stripWidth - 0.008, stripWidth, vUv.x);
                    col = mix(col, gateBlack, lip * 0.85);
                } else {
                    float lipRight = smoothstep(0.985, 1.0, vUv.x);
                    col = mix(col, gateBlack, lipRight * 0.80);
                }
            } else {
                // WIDE_16_9 — Clean soft corner darkening
                vec2 gatePos = (vUv - center + uWeaveOffset * 0.18) * vec2(aspect, 1.0);
                float dGate = roundedBoxSDF(gatePos, vec2(0.496 * aspect, 0.494), 0.022);
                float mask = 1.0 - smoothstep(-0.003, 0.009, dGate);
                col = mix(gateBlack, col, mask);
            }

            gl_FragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
        }
    """

    fun buildProgram(vertexSrc: String, fragmentSrc: String): Int {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, vertexSrc)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, fragmentSrc)
        val program = GLES20.glCreateProgram()
        GLES20.glAttachShader(program, vShader)
        GLES20.glAttachShader(program, fShader)
        GLES20.glLinkProgram(program)
        val linkStatus = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetProgramInfoLog(program)
            GLES20.glDeleteProgram(program)
            error("GLSL program link failed: $log")
        }
        GLES20.glDeleteShader(vShader)
        GLES20.glDeleteShader(fShader)
        return program
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val compiled = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] != GLES20.GL_TRUE) {
            val log = GLES20.glGetShaderInfoLog(shader)
            GLES20.glDeleteShader(shader)
            error("GLSL shader compile failed ($type): $log")
        }
        return shader
    }
}
