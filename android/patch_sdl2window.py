p = "src/window/SDL2Window.cpp"
s = open(p).read()
if "ARX_ANDROID_RESIZE" in s:
    print("SDL2Window.cpp sudah dipatch, dilewati")
else:
    old = "\t\t\t\t\t\tif(newSize != m_mode.resolution && !m_fullscreen) {\n"
    assert s.count(old) == 1, "pola SIZE_CHANGED tidak cocok persis 1x"
    new = ("\t\t\t\t\t\t#if defined(__ANDROID__) // ARX_ANDROID_RESIZE\n"
           "\t\t\t\t\t\tif(newSize != m_mode.resolution) {\n"
           "\t\t\t\t\t\t#else\n"
           + old +
           "\t\t\t\t\t\t#endif\n")
    open(p, "w").write(s.replace(old, new))
    print("SDL2Window.cpp dipatch")
