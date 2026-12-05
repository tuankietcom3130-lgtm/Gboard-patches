// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0
package dev.jason.gboardpatches.extension.frostedglass;

/**
 * Miuix GlassEdge, Vertical preset, from compose-miuix-ui/miuix
 * revision d15a2e270566cab3c5348e2439f9404f3a00681a.
 * Assembled verbatim from MaterialAgsl.kt, EdgeStrokeShader.kt and GlassShaderCore.kt;
 * only Kotlin interpolation is resolved. No changes to AGSL calculations.
 */
final class GboardMiuixGlassShaderSource {
    private GboardMiuixGlassShaderSource() {}
    static final String GLASS_EDGE =
        "uniform float2 in_size;         // component size\n" +
        "uniform float4 in_radii;        // topLeft, topRight, bottomRight, bottomLeft\n" +
        "uniform float in_smoothing;     // 0 = circular corner, 1 = continuous corner\n" +
        "\n" +
        "float roundedBoxSdf(float2 p, float2 b, float r) {\n" +
        "    float2 d = p - b + r;\n" +
        "    return min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - r;\n" +
        "}\n" +
        "\n" +
        "float supercircleSdf(float2 off, float tile) {\n" +
        "    float2 q = max(float2(0.0), (float2(tile) + off) / tile);\n" +
        "    float hi = max(q.x, q.y);\n" +
        "    float ratio = (hi == 0.0) ? 0.0 : clamp(min(q.x, q.y) / hi, 0.0, 1.0);\n" +
        "    float fit = ((((-0.7391197269 * ratio + 2.4034927648) * ratio + -2.4907319173) * ratio + 0.4768708960) * ratio + 0.4747847594);\n" +
        "    float len = length(q);\n" +
        "    float distBase = (len + 1.0) - 1.0 / (1.0 - ratio * ratio * clamp(len, 0.0, 1.0) * fit);\n" +
        "    return min(max(tile + off.x, tile + off.y), 0.0) + tile * (distBase - 1.0);\n" +
        "}\n" +
        "\n" +
        "float pickRadius(float2 local, float2 b) {\n" +
        "    float top = (local.x < b.x) ? in_radii.x : in_radii.y;\n" +
        "    float bottom = (local.x < b.x) ? in_radii.w : in_radii.z;\n" +
        "    return min((local.y < b.y) ? top : bottom, min(b.x, b.y));\n" +
        "}\n" +
        "\n" +
        "float sdfShape(float2 p, float2 b, float r) {\n" +
        "    float box = roundedBoxSdf(p, b, r);\n" +
        "    float minHalf = min(b.x, b.y);\n" +
        "    if (in_smoothing <= 0.001 || r < 0.5 || (minHalf - r) <= 1.0) {\n" +
        "        return box;\n" +
        "    }\n" +
        "    float tile = min(1.5286649465560913 * r, minHalf);\n" +
        "    return mix(box, supercircleSdf(p - b, tile), in_smoothing);\n" +
        "}\n" +
        "\n" +
        "// Distance to the silhouette from a point in component space. Negative inside.\n" +
        "float silhouetteSdf(float2 local) {\n" +
        "    float2 b = in_size * 0.5;\n" +
        "    return sdfShape(abs(local - b), b, pickRadius(local, b));\n" +
        "}\n" +
        "const float3 kLumaWeights = float3(0.2126, 0.7152, 0.0722);\n" +
        "\n" +
        "float luma(float3 color) {\n" +
        "    return dot(color, kLumaWeights);\n" +
        "}\n" +
        "\n" +
        "float smooth5Map(float t) {\n" +
        "    t = clamp(mix(0.5, 1.0, t), 0.0, 1.0);\n" +
        "    t = t * t * t * (t * (t * 6.0 - 15.0) + 10.0);\n" +
        "    return (t - 0.5) * 2.0;\n" +
        "}\n" +
        "\n" +
        "// Depth 0 at the silhouette, 1 once the surface is flat. `p` shapes how fast it gets there.\n" +
        "float edgeCurve(float x, float p) {\n" +
        "    if (x >= 0.85) return 1.0;\n" +
        "    float c = smooth5Map(sqrt(clamp(x, 0.0, 1.0)));\n" +
        "    return 1.0 - pow(1.0 - c, p);\n" +
        "}\n" +
        "\n" +
        "// Slope of `edgeCurve` in `x`.\n" +
        "//\n" +
        "// The rim profile is differentiated in closed form. A one-pixel step would be a sixth of the band\n" +
        "// on the downscaled layer this pass runs on, and a step that coarse averages the turn away: the\n" +
        "// tilt it reports inside the band comes out several times the real one, and the rim reads as a dome\n" +
        "// rather than an edge.\n" +
        "float edgeCurveSlope(float x, float p) {\n" +
        "    if (x >= 0.85) return 0.0;\n" +
        "    float t = sqrt(clamp(x, 0.000001, 1.0));\n" +
        "    float u = 0.5 + 0.5 * t;\n" +
        "    float um = u - 1.0;\n" +
        "    float c = smooth5Map(t);\n" +
        "    // d(smooth5Map(sqrt x))/dx, the quintic's derivative carried through the square root.\n" +
        "    float slope = 15.0 * u * u * um * um / t;\n" +
        "    return p * pow(max(1.0 - c, 0.0), p - 1.0) * slope;\n" +
        "}\n" +
        "\n" +
        "// Direction the distance field grows in: a unit vector pointing out of the shape. The unshaped\n" +
        "// field is locally a plane, so a half-pixel difference reads it exactly.\n" +
        "float2 sdfGradient(float2 local) {\n" +
        "    float dx = silhouetteSdf(local + float2(0.5, 0.0)) - silhouetteSdf(local - float2(0.5, 0.0));\n" +
        "    float dy = silhouetteSdf(local + float2(0.0, 0.5)) - silhouetteSdf(local - float2(0.0, 0.5));\n" +
        "    float2 gradient = float2(dx, dy);\n" +
        "    float length2d = length(gradient);\n" +
        "    return (length2d < 0.0001) ? float2(0.0) : gradient / length2d;\n" +
        "}\n" +
        "\n" +
        "// Lifts a colour toward white without clipping: the gain is applied around a luminance-dependent\n" +
        "// pivot, so bright pixels move less than dark ones.\n" +
        "float3 liftToward(float3 color, float amount) {\n" +
        "    float v = luma(color);\n" +
        "    float w = smoothstep(0.0, 0.5, v);\n" +
        "    float k = mix(1.0 - v, v, w);\n" +
        "    float gain = 1.0 + smoothstep(0.0, 1.0, amount) * mix(0.75, 0.4, w);\n" +
        "    return (color + k) * gain - k;\n" +
        "}\n" +
        "\n" +
        "float dynamicAdd(float3 color) {\n" +
        "    float toWhite = smoothstep(0.2, 1.0, distance(float3(1.0), color));\n" +
        "    return mix(0.8, mix(0.2, 1.0, toWhite), luma(color));\n" +
        "}\n" +
        "\n" +
        "// acos is not worth its cost here; this is the usual sqrt-based polynomial fit.\n" +
        "float lightFalloff(float3 normal, float3 direction, float intensity, float angleRange) {\n" +
        "    float dp = dot(normal, direction);\n" +
        "    float d = clamp(dp, -1.0, 1.0);\n" +
        "    float u = 1.0 - d;\n" +
        "    float positive = sqrt(u) * (u * (u * 0.04587603 + 0.10884186) + 1.41502593);\n" +
        "    float angle = (d < 0.0) ? (3.14159265 - positive) : positive;\n" +
        "    return max(dp, 0.0) * max(intensity * (1.0 - angle / max(angleRange, 0.0001)), 0.0);\n" +
        "}\n" +
        "\n" +
        "// How much light the rim carries where neither directional light reaches. Calibrated so the sides\n" +
        "// between the two lit arcs come out about a dozen levels above the surface.\n" +
        "const float kEdgeAmbient = 0.24;\n" +
        "\n" +
        "// How much of the rim band the light rides, measured from the silhouette inward. The band itself\n" +
        "// is what bends the refraction ray; the highlight drawn on it is a hairline.\n" +
        "const float kRimBandFraction = 0.33;\n" +
        "\n" +
        "// How far the two lights lift a surface of `color`, in `[0, 1]`. The second light points the\n" +
        "// opposite way in x and y, so one direction lights both sides of the shape.\n" +
        "float rimLighten(float3 normal, float4 lightDir, float2 amounts, float3 color) {\n" +
        "    float3 lit = float3(normal.x, -normal.y, normal.z);\n" +
        "    float primary = lightFalloff(lit, lightDir.xyz, amounts.x, lightDir.w);\n" +
        "    float opposite = lightFalloff(lit, lightDir.xyz * float3(-1.0, -1.0, 1.0), amounts.y, lightDir.w);\n" +
        "    // Two opposed lights alone leave two lit arcs and two dark ones. An ambient term proportional\n" +
        "    // to how far the rim has turned away from the viewer joins them up.\n" +
        "    float edgeFactor = clamp(length(lit.xy), 0.0, 1.0);\n" +
        "    float raw = clamp(primary + opposite + kEdgeAmbient * edgeFactor, 0.0, 1.0) * dynamicAdd(color);\n" +
        "    raw = pow(clamp(raw, 0.0, 1.0), 0.85);\n" +
        "    // A soft knee, tighter over a bright backdrop: full light lifts the rim about half way, never\n" +
        "    // to white. Without it the whole edge band clips and the hairline has nothing left to sit on.\n" +
        "    float knee = mix(1.0, 0.7, smoothstep(0.0, 0.5, luma(color)));\n" +
        "    return raw / (raw + knee);\n" +
        "}\n" +
        "\n" +
        "// The steepest the bevel is allowed to get, as a rise over a run.\n" +
        "//\n" +
        "// The closed-form slope runs to the thousands at the silhouette, which stands the normal on end and\n" +
        "// hands both lights everything they can take. The cap keeps the highlight a hairline.\n" +
        "const float kMaxBevelSlope = 1.7;\n" +
        "uniform float2 in_halfViewFloor; // half size, floored, so the fold lands on a pixel boundary\n" +
        "uniform float2 in_strokeBand;    // stroke width, bevel\n" +
        "uniform float4 in_strokeColor;   // stroke rgb, stroke opacity\n" +
        "uniform float in_strokeAlpha;    // stroke opacity multiplier\n" +
        "uniform float4 in_light1;        // direction xyz, intensity\n" +
        "uniform float4 in_light1Color;   // colour rgb, unused\n" +
        "uniform float4 in_light2;        // direction xyz, intensity\n" +
        "uniform float4 in_light2Color;   // colour rgb, unused\n" +
        "\n" +
        "uniform float4 in_rimEdge;      // edge width, edge pow, surface opacity, unused\n" +
        "uniform float4 in_lightDir;     // direction xyz, angle range * pi\n" +
        "uniform float4 in_lightAmt;     // intensity, opposite intensity, unused, unused\n" +
        "uniform float4 in_surface;      // the material's own colour, standing in for what is underneath\n" +
        "\n" +
        "float3 rimNormal(float2 coord, float2 half2d, float sdf, float radius, float inner) {\n" +
        "    float2 offset = coord - in_halfViewFloor;\n" +
        "    float2 folded = abs(offset);\n" +
        "    // Lift the point off the surface. Depth is measured in the rim band, height in pixels.\n" +
        "    float depth = smoothstep(-inner, 0.0, sdf);\n" +
        "    float3 point = float3(folded, -sqrt(max(inner * inner - depth * depth, 0.0)));\n" +
        "\n" +
        "    float bevel = max(radius, inner);\n" +
        "    float2 reference = half2d - bevel;\n" +
        "    reference.x = min(reference.x, folded.x);\n" +
        "    reference.y = min(reference.y, folded.y);\n" +
        "    float2 toPoint = point.xy - reference;\n" +
        "    float len = length(toPoint);\n" +
        "    reference += ((len > 0.0001) ? toPoint / len : float2(0.0, 1.0)) * (bevel - inner);\n" +
        "\n" +
        "    // Inside the reference the surface is flat and faces straight away from the lights.\n" +
        "    if (folded.x < reference.x || folded.y < reference.y) return float3(0.0, 0.0, -1.0);\n" +
        "\n" +
        "    float3 normal = normalize(point - float3(reference, 0.0));\n" +
        "    normal.xy *= sign(offset);\n" +
        "    return normal;\n" +
        "}\n" +
        "float3 edgeStrokeLights(float3 normal) {\n" +
        "    float3 rgb = float3(0.0);\n" +
        "    float lit1 = clamp(dot(normal, in_light1.xyz) * (-normal.y), 0.0, 1.0);\n" +
        "    rgb += in_light1Color.rgb * (lit1 * lit1 * in_light1.w);\n" +
        "    float lit2 = clamp(dot(normal, in_light2.xyz) * normal.y, 0.0, 1.0);\n" +
        "    rgb += in_light2Color.rgb * (lit2 * lit2 * in_light2.w);\n" +
        "    return rgb;\n" +
        "}\n" +
        "\n" +
        "half4 main(float2 coord) {\n" +
        "    float d = silhouetteSdf(coord);\n" +
        "    float cov = clamp(0.5 - d, 0.0, 1.0);\n" +
        "\n" +
        "    float2 half2d = in_size * 0.5;\n" +
        "    float2 folded = abs(coord - half2d);\n" +
        "    float radius = pickRadius(coord, half2d);\n" +
        "    float inner = max(in_strokeBand.y, 0.5);\n" +
        "    float bevel = max(radius, inner);\n" +
        "    float edge = max(in_rimEdge.x * kRimBandFraction, 1.0);\n" +
        "\n" +
        "    // The stroke lights the band and a ring outside it, the rim a hairline of the band; everything\n" +
        "    // else is the flat interior.\n" +
        "    bool strokeInterior = folded.x < half2d.x - bevel && folded.y < half2d.y - bevel;\n" +
        "    bool rimInterior = d > 0.5 || -d >= edge * 0.85;\n" +
        "    if (strokeInterior && rimInterior) return half4(0.0);\n" +
        "\n" +
        "    float3 rgb = float3(0.0);\n" +
        "    float alpha = 0.0;\n" +
        "\n" +
        "    if (!strokeInterior) {\n" +
        "        float width = max(in_strokeBand.x, 0.75);\n" +
        "        float band = smoothstep(-width, -width + 1.0, d);\n" +
        "        float3 base = in_strokeColor.rgb * (in_strokeColor.a * band * band);\n" +
        "        float3 normal = rimNormal(coord, half2d, d, radius, inner);\n" +
        "        // One cov: the mask supplies the other, as the standalone stroke pass did.\n" +
        "        float3 light = (base + edgeStrokeLights(normal)) * (in_strokeAlpha * cov);\n" +
        "        rgb += light;\n" +
        "        alpha += clamp(max(max(light.r, light.g), light.b), 0.0, 1.0);\n" +
        "    }\n" +
        "\n" +
        "    if (!rimInterior) {\n" +
        "        float2 gradient = sdfGradient(coord);\n" +
        "        if (length(gradient) >= 0.5) {\n" +
        "            float depth = clamp(-d / edge, 0.0, 1.0);\n" +
        "            float slope = min(edgeCurveSlope(depth, in_rimEdge.y), kMaxBevelSlope);\n" +
        "            float3 normal = normalize(float3(gradient * slope, 1.0));\n" +
        "            float lighten = rimLighten(normal, in_lightDir, in_lightAmt.xy, in_surface.rgb);\n" +
        "            float3 added = max(liftToward(in_surface.rgb, lighten) - in_surface.rgb, float3(0.0));\n" +
        "            float3 light = added * (in_rimEdge.z * cov);\n" +
        "            rgb += light;\n" +
        "            alpha += clamp(max(max(light.r, light.g), light.b), 0.0, 1.0);\n" +
        "        }\n" +
        "    }\n" +
        "\n" +
        "    // Premultiplied; the alpha carries the sum of both lights, as the two passes did.\n" +
        "    return half4(half3(rgb), half(clamp(alpha, 0.0, 1.0)));\n" +
        "}";
    static final String EDGE_STROKE =
        "uniform float2 in_size;         // component size\n" +
        "uniform float4 in_radii;        // topLeft, topRight, bottomRight, bottomLeft\n" +
        "uniform float in_smoothing;     // 0 = circular corner, 1 = continuous corner\n" +
        "\n" +
        "float roundedBoxSdf(float2 p, float2 b, float r) {\n" +
        "    float2 d = p - b + r;\n" +
        "    return min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - r;\n" +
        "}\n" +
        "\n" +
        "float supercircleSdf(float2 off, float tile) {\n" +
        "    float2 q = max(float2(0.0), (float2(tile) + off) / tile);\n" +
        "    float hi = max(q.x, q.y);\n" +
        "    float ratio = (hi == 0.0) ? 0.0 : clamp(min(q.x, q.y) / hi, 0.0, 1.0);\n" +
        "    float fit = ((((-0.7391197269 * ratio + 2.4034927648) * ratio + -2.4907319173) * ratio + 0.4768708960) * ratio + 0.4747847594);\n" +
        "    float len = length(q);\n" +
        "    float distBase = (len + 1.0) - 1.0 / (1.0 - ratio * ratio * clamp(len, 0.0, 1.0) * fit);\n" +
        "    return min(max(tile + off.x, tile + off.y), 0.0) + tile * (distBase - 1.0);\n" +
        "}\n" +
        "\n" +
        "float pickRadius(float2 local, float2 b) {\n" +
        "    float top = (local.x < b.x) ? in_radii.x : in_radii.y;\n" +
        "    float bottom = (local.x < b.x) ? in_radii.w : in_radii.z;\n" +
        "    return min((local.y < b.y) ? top : bottom, min(b.x, b.y));\n" +
        "}\n" +
        "\n" +
        "float sdfShape(float2 p, float2 b, float r) {\n" +
        "    float box = roundedBoxSdf(p, b, r);\n" +
        "    float minHalf = min(b.x, b.y);\n" +
        "    if (in_smoothing <= 0.001 || r < 0.5 || (minHalf - r) <= 1.0) {\n" +
        "        return box;\n" +
        "    }\n" +
        "    float tile = min(1.5286649465560913 * r, minHalf);\n" +
        "    return mix(box, supercircleSdf(p - b, tile), in_smoothing);\n" +
        "}\n" +
        "\n" +
        "// Distance to the silhouette from a point in component space. Negative inside.\n" +
        "float silhouetteSdf(float2 local) {\n" +
        "    float2 b = in_size * 0.5;\n" +
        "    return sdfShape(abs(local - b), b, pickRadius(local, b));\n" +
        "}\n" +
        "uniform float2 in_halfViewFloor; // half size, floored, so the fold lands on a pixel boundary\n" +
        "uniform float2 in_strokeBand;    // stroke width, bevel\n" +
        "uniform float4 in_strokeColor;   // stroke rgb, stroke opacity\n" +
        "uniform float in_strokeAlpha;    // surface opacity\n" +
        "uniform float4 in_light1;        // direction xyz, intensity\n" +
        "uniform float4 in_light1Color;   // colour rgb, unused\n" +
        "uniform float4 in_light2;        // direction xyz, intensity\n" +
        "uniform float4 in_light2Color;   // colour rgb, unused\n" +
        "\n" +
        "float3 rimNormal(float2 coord, float2 half2d, float sdf, float radius, float inner) {\n" +
        "    float2 offset = coord - in_halfViewFloor;\n" +
        "    float2 folded = abs(offset);\n" +
        "    // Lift the point off the surface. Depth is measured in the rim band, height in pixels.\n" +
        "    float depth = smoothstep(-inner, 0.0, sdf);\n" +
        "    float3 point = float3(folded, -sqrt(max(inner * inner - depth * depth, 0.0)));\n" +
        "\n" +
        "    float bevel = max(radius, inner);\n" +
        "    float2 reference = half2d - bevel;\n" +
        "    reference.x = min(reference.x, folded.x);\n" +
        "    reference.y = min(reference.y, folded.y);\n" +
        "    float2 toPoint = point.xy - reference;\n" +
        "    float len = length(toPoint);\n" +
        "    reference += ((len > 0.0001) ? toPoint / len : float2(0.0, 1.0)) * (bevel - inner);\n" +
        "\n" +
        "    // Inside the reference the surface is flat and faces straight away from the lights.\n" +
        "    if (folded.x < reference.x || folded.y < reference.y) return float3(0.0, 0.0, -1.0);\n" +
        "\n" +
        "    float3 normal = normalize(point - float3(reference, 0.0));\n" +
        "    normal.xy *= sign(offset);\n" +
        "    return normal;\n" +
        "}\n" +
        "float3 edgeStrokeLights(float3 normal) {\n" +
        "    float3 rgb = float3(0.0);\n" +
        "    float lit1 = clamp(dot(normal, in_light1.xyz) * (-normal.y), 0.0, 1.0);\n" +
        "    rgb += in_light1Color.rgb * (lit1 * lit1 * in_light1.w);\n" +
        "    float lit2 = clamp(dot(normal, in_light2.xyz) * normal.y, 0.0, 1.0);\n" +
        "    rgb += in_light2Color.rgb * (lit2 * lit2 * in_light2.w);\n" +
        "    return rgb;\n" +
        "}\n" +
        "half4 main(float2 coord) {\n" +
        "    float2 half2d = in_size * 0.5;\n" +
        "    float2 folded = abs(coord - half2d);\n" +
        "    float radius = pickRadius(coord, half2d);\n" +
        "    float inner = max(in_strokeBand.y, 0.5);\n" +
        "    float bevel = max(radius, inner);\n" +
        "\n" +
        "    // The interior has no rim to light, and it is most of the surface.\n" +
        "    if (folded.x < half2d.x - bevel && folded.y < half2d.y - bevel) return half4(0.0);\n" +
        "\n" +
        "    float sdf = silhouetteSdf(coord);\n" +
        "    // A near-step band hugging the outer edge, squared by compositing it twice.\n" +
        "    float width = max(in_strokeBand.x, 0.75);\n" +
        "    float band = smoothstep(-width, -width + 1.0, sdf);\n" +
        "    float3 rgb = in_strokeColor.rgb * (in_strokeColor.a * band * band);\n" +
        "    float3 normal = rimNormal(coord, half2d, sdf, radius, inner);\n" +
        "    rgb += edgeStrokeLights(normal);\n" +
        "    // Light only: alpha stays at zero so a transparent surface never gains opacity from the rim.\n" +
        "    float coverage = clamp(0.5 - sdf, 0.0, 1.0);\n" +
        "    float3 light = rgb * (in_strokeAlpha * coverage);\n" +
        "    // Premultiplied, so the alpha has to match the light: one whose channels sit above its own\n" +
        "    // alpha is clamped away.\n" +
        "    return half4(half3(light), half(clamp(max(max(light.r, light.g), light.b), 0.0, 1.0)));\n" +
        "}";
    static final String GLASS_SHADOW =
        "uniform float2 in_size;         // component size\n" +
        "uniform float4 in_radii;        // topLeft, topRight, bottomRight, bottomLeft\n" +
        "uniform float in_smoothing;     // 0 = circular corner, 1 = continuous corner\n" +
        "\n" +
        "float roundedBoxSdf(float2 p, float2 b, float r) {\n" +
        "    float2 d = p - b + r;\n" +
        "    return min(max(d.x, d.y), 0.0) + length(max(d, float2(0.0))) - r;\n" +
        "}\n" +
        "\n" +
        "float supercircleSdf(float2 off, float tile) {\n" +
        "    float2 q = max(float2(0.0), (float2(tile) + off) / tile);\n" +
        "    float hi = max(q.x, q.y);\n" +
        "    float ratio = (hi == 0.0) ? 0.0 : clamp(min(q.x, q.y) / hi, 0.0, 1.0);\n" +
        "    float fit = ((((-0.7391197269 * ratio + 2.4034927648) * ratio + -2.4907319173) * ratio + 0.4768708960) * ratio + 0.4747847594);\n" +
        "    float len = length(q);\n" +
        "    float distBase = (len + 1.0) - 1.0 / (1.0 - ratio * ratio * clamp(len, 0.0, 1.0) * fit);\n" +
        "    return min(max(tile + off.x, tile + off.y), 0.0) + tile * (distBase - 1.0);\n" +
        "}\n" +
        "\n" +
        "float pickRadius(float2 local, float2 b) {\n" +
        "    float top = (local.x < b.x) ? in_radii.x : in_radii.y;\n" +
        "    float bottom = (local.x < b.x) ? in_radii.w : in_radii.z;\n" +
        "    return min((local.y < b.y) ? top : bottom, min(b.x, b.y));\n" +
        "}\n" +
        "\n" +
        "float sdfShape(float2 p, float2 b, float r) {\n" +
        "    float box = roundedBoxSdf(p, b, r);\n" +
        "    float minHalf = min(b.x, b.y);\n" +
        "    if (in_smoothing <= 0.001 || r < 0.5 || (minHalf - r) <= 1.0) {\n" +
        "        return box;\n" +
        "    }\n" +
        "    float tile = min(1.5286649465560913 * r, minHalf);\n" +
        "    return mix(box, supercircleSdf(p - b, tile), in_smoothing);\n" +
        "}\n" +
        "\n" +
        "// Distance to the silhouette from a point in component space. Negative inside.\n" +
        "float silhouetteSdf(float2 local) {\n" +
        "    float2 b = in_size * 0.5;\n" +
        "    return sdfShape(abs(local - b), b, pickRadius(local, b));\n" +
        "}\n" +
        "uniform float2 in_shadowOffset;  // displacement in pixels\n" +
        "uniform float2 in_shadowShape;   // reach, dispersion\n" +
        "uniform float4 in_shadowColor;   // rgb, strength\n" +
        "\n" +
        "half4 main(float2 coord) {\n" +
        "    float d = silhouetteSdf(coord - in_shadowOffset);\n" +
        "    float reach = max(in_shadowShape.x, 0.5);\n" +
        "    float t = clamp(1.0 - d / reach, 0.0, 1.0);\n" +
        "    // Dispersion reshapes the falloff: below a half it hugs the edge, above it spreads and thins.\n" +
        "    float falloff = pow(t, 1.0 / max(in_shadowShape.y, 0.05));\n" +
        "    float a = falloff * in_shadowColor.a;\n" +
        "    return half4(half3(in_shadowColor.rgb * a), half(a));\n" +
        "}";
}
