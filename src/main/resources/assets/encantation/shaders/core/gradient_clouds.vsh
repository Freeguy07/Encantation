#version 150

in vec3 Position;
in vec4 Color;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec2 CloudOffsetXZ;
uniform float CloudRelativeY;

out float vertexDistance;
out vec4 vertexColor;
out float cloudLocalY;
out float playerRelY;
out vec3 worldRelPos;

void main() {
    gl_Position = ProjMat * ModelViewMat * vec4(Position, 1.0);

    vec2 relXZ = Position.xz + CloudOffsetXZ;
    float relY = Position.y + CloudRelativeY;
    vertexDistance = length(relXZ);
    vertexColor = Color;
    cloudLocalY = Position.y;
    playerRelY = relY;
    worldRelPos = vec3(relXZ.x, relY, relXZ.y);
}
