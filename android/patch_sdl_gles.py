import re
p = "/tmp/sdl/src/video/SDL_video.c"
s = open(p).read()
m = re.search(r"int SDL_GL_SetAttribute\(SDL_GLattr attr, int value\)\s*\{", s)
assert m, "SDL_GL_SetAttribute tidak ditemukan di SDL_video.c"
# Renderer GLES Arx = fixed-function OpenGL ES 1.x (Common profile),
# jadi context dipaksa ES 1.1 (didukung hampir semua GPU Android, ringan).
patch = ("\n    if (attr == SDL_GL_CONTEXT_PROFILE_MASK) { value = SDL_GL_CONTEXT_PROFILE_ES; }"
         "\n    if (attr == SDL_GL_CONTEXT_MAJOR_VERSION) { value = 1; }"
         "\n    if (attr == SDL_GL_CONTEXT_MINOR_VERSION) { value = 1; }"
         "\n    if (attr == SDL_GL_CONTEXT_FLAGS) { value = 0; }")
open(p, "w").write(s[:m.end()] + patch + s[m.end():])
print("SDL dipatch: profil GL dipaksa ke OpenGL ES 1.1")
