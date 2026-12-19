package com.metrorush.game

import android.opengl.GLES30

object ShaderLib {

    // Curved-world Subway Surfers vertex shader (supports vertex colors + optional texture + toon/Blinn-Phong shading + distance fog!)
    const val WORLD_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec2 aUv;
layout(location = 3) in vec3 aColor;

uniform mat4 uModel;
uniform mat4 uViewProj;
uniform vec2 uCurve;       // x = side bend, y = downward drop per z^2
uniform vec3 uCamPos;
uniform vec2 uUvScale;
uniform vec2 uUvOffset;

out vec3 vNormalW;
out vec3 vColor;
out vec2 vUv;
out float vDist;
out vec3 vWorldPos;

void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    float dz = max(0.0, uCamPos.z - wp.z);
    // Classic Subway Surfers world curve bending horizon down & softly swaying!
    wp.y -= uCurve.y * dz * dz;
    wp.x += uCurve.x * dz * dz;

    vWorldPos = wp.xyz;
    vNormalW = normalize(mat3(uModel) * aNormal);
    vColor = aColor;
    vUv = aUv * uUvScale + uUvOffset;
    vDist = dz;
    gl_Position = uViewProj * wp;
}
"""

    const val WORLD_FRAG = """#version 300 es
precision mediump float;
in vec3 vNormalW;
in vec3 vColor;
in vec2 vUv;
in float vDist;
in vec3 vWorldPos;

uniform vec3 uTint;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uAmbientSky;
uniform vec3 uAmbientGround;
uniform vec3 uFogColor;
uniform vec2 uFogRange;
uniform highp vec3 uCamPos;
uniform float uRoughness;
uniform float uMetallic;
uniform float uEmission;
uniform int uUseTex;
uniform sampler2D uTex;

out vec4 fragColor;

void main() {
    vec3 albedo = vColor * uTint;
    if (uUseTex == 1) {
        albedo *= texture(uTex, vUv).rgb;
    }

    vec3 N = normalize(vNormalW);
    vec3 L = normalize(uSunDir);
    vec3 V = normalize(uCamPos - vWorldPos);
    vec3 H = normalize(L + V);

    // Stylized warm/cool hemisphere fill + soft wrapped sunlight for vibrant arcade readability!
    float ndl = max(dot(N, L), 0.0);
    float wrap = clamp((dot(N, L) + 0.35) / 1.35, 0.0, 1.0);
    float hemi = clamp(N.y * 0.5 + 0.5, 0.0, 1.0);

    vec3 amb = mix(uAmbientGround, uAmbientSky, hemi);
    float shininess = mix(96.0, 10.0, clamp(uRoughness, 0.05, 1.0));
    float spec = pow(max(dot(N, H), 0.0), shininess) * mix(0.65, 0.12, uRoughness) * (0.45 + 0.55 * uMetallic);
    // Crisp Fresnel rim light gives characters & trains gorgeous cartoon pop!
    float rim = pow(1.0 - max(dot(N, V), 0.0), 3.0) * 0.22;

    vec3 lit = albedo * (amb + uSunColor * (0.55 * ndl + 0.45 * wrap))
             + uSunColor * spec
             + uAmbientSky * rim
             + albedo * uEmission;

    float fogT = smoothstep(uFogRange.x, uFogRange.y, vDist);
    vec3 finalCol = mix(lit, uFogColor, fogT);
    fragColor = vec4(finalCol, 1.0);
}
"""

    // Sky Dome fullscreen vertical gradient + glowing sun disc!
    const val SKY_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec2 aPos;
out vec2 vUv;
void main() {
    vUv = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.999, 1.0);
}
"""

    const val SKY_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform vec3 uSkyTop;
uniform vec3 uSkyMid;
uniform vec3 uSkyHorizon;
uniform vec3 uSunGlow;
uniform float uTime;
out vec4 fragColor;

void main() {
    float h = vUv.y;
    vec3 col = h > 0.52
        ? mix(uSkyMid, uSkyTop, smoothstep(0.52, 0.98, h))
        : mix(uSkyHorizon, uSkyMid, smoothstep(0.18, 0.52, h));

    // Stylized glowing sun low above the tracks (crisp, non-blowing halo!)
    vec2 sunPos = vec2(0.50, 0.62);
    float d = length((vUv - sunPos) * vec2(0.75, 1.35));
    float halo = exp(-d * 5.0) * 0.30;
    float disc = smoothstep(0.095, 0.055, d) * 0.54;
    col += uSunGlow * (halo + disc);

    // Subtle soft drifting cartoon cloud bands
    float cloudBand = smoothstep(0.50, 0.68, h) * (1.0 - smoothstep(0.78, 0.95, h));
    float c1 = sin(vUv.x * 11.0 + uTime * 0.08) * cos(vUv.x * 5.0 - uTime * 0.05);
    float c2 = smoothstep(0.25, 0.72, c1 + (0.72 - h) * 1.4);
    col = mix(col, vec3(1.0, 0.98, 0.95), c2 * cloudBand * 0.28);

    fragColor = vec4(col, 1.0);
}
"""

    // Soft blob shadows & billboard particles (curved with the world!)
    const val SPRITE_VERT = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uModel;
uniform mat4 uViewProj;
uniform vec2 uCurve;
uniform vec3 uCamPos;
out vec2 vUv;
void main() {
    vec4 wp = uModel * vec4(aPos, 1.0);
    float dz = max(0.0, uCamPos.z - wp.z);
    wp.y -= uCurve.y * dz * dz;
    wp.x += uCurve.x * dz * dz;
    vUv = aUv;
    gl_Position = uViewProj * wp;
}
"""

    const val SPRITE_FRAG = """#version 300 es
precision mediump float;
in vec2 vUv;
uniform sampler2D uTex;
uniform vec4 uColor;
out vec4 fragColor;
void main() {
    vec4 t = texture(uTex, vUv);
    fragColor = vec4(t.rgb * uColor.rgb, t.a * uColor.a);
}
"""

    fun link(vertSrc: String, fragSrc: String): Int {
        val vs = compile(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compile(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val st = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, st, 0)
        if (st[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(prog)
            throw RuntimeException("GL program link failed: $log")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, src)
        GLES30.glCompileShader(s)
        val st = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, st, 0)
        if (st[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(s)
            throw RuntimeException("GL shader compile failed: $log")
        }
        return s
    }
}
