#version 120

// Moves one moving part and shades it as the block buffer's path does. There is no fragment shader: textures,
// lightmap, alpha test and fog stay the game's.

attribute vec3 position;
attribute vec4 colour;
attribute vec4 texture; // the place on the atlas, then the light a face has of its own: block, sky
attribute vec4 normal;  // zero for a face without shading; w is 1 for a face that takes the paint

// 0-2 the place, 3-5 the turn of the normals, by rows; 6 the paint; 7 the light where the part stands: block, sky
uniform vec4 part[8];

void main() {
    vec4 at = vec4(position, 1.0);
    vec4 placed = vec4(dot(part[0], at), dot(part[1], at), dot(part[2], at), 1.0);

    float shade = 1.0;
    vec3 turned = vec3(dot(part[3].xyz, normal.xyz), dot(part[4].xyz, normal.xyz), dot(part[5].xyz, normal.xyz));
    float size = length(turned);
    if (size > 0.0) {
        turned /= size;
        vec3 square = turned * turned;
        shade = min(square.x * 0.6 + square.y * (3.0 + turned.y) / 4.0 + square.z * 0.8, 1.0);
    }
    // the block buffer holds whole steps of a colour, rounded down
    vec3 steps = floor(colour.rgb * 255.0 + 0.5) * shade * mix(vec3(1.0), part[6].rgb, normal.w);
    gl_FrontColor = vec4(floor(steps + 0.002) / 255.0, colour.a);

    gl_TexCoord[0] = gl_TextureMatrix[0] * vec4(texture.xy, 0.0, 1.0);
    gl_TexCoord[1] = gl_TextureMatrix[1] * vec4(max(texture.zw, part[7].xy), 0.0, 1.0);

    vec4 seen = gl_ModelViewMatrix * placed;
    gl_Position = gl_ProjectionMatrix * seen;
    gl_ClipVertex = seen;
#ifdef RADIAL_FOG
    gl_FogFragCoord = length(seen.xyz);
#else
    gl_FogFragCoord = abs(seen.z);
#endif
}
