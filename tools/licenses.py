#!/usr/bin/env python3
"""Collects the licenses of everything inside the app into app/src/main/assets/licenses, for its credits page.

Run it again when a core or a library changes. Needs the source copies that build-blastem.sh and build-garden.sh make, and
the NDK. The list of Dolphin's libraries is what the build of libgarden.so really read, and this stops when one is missing here.
"""
import json, os, re, subprocess, sys
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sdk = os.environ["ANDROID_HOME"]
dolphin, blastem = f"{root}/build/garden/dolphin", f"{root}/build/cores/blastem-arm64-v8a"
ext, out = f"{dolphin}/Externals", f"{root}/app/src/main/assets/licenses"
read = lambda p: open(p, encoding="utf-8", errors="replace").read().strip() + "\n"

GPL = "GNU GPL, version 3"
notice = read(f"{sdk}/ndk/28.2.13676358/NOTICE.toolchain")
at = notice.index("The LLVM Project is under the Apache License v2.0 with LLVM Exceptions")
llvm = notice[at:notice.index("==============================================================================\nSoftware from third parties", at)]
apache = llvm[llvm.index("                                 Apache License"):llvm.index("---- LLVM Exceptions")].strip() + "\n"
kothe = read(f"{ext}/FreeSurround/source/FreeSurroundDecoder.cpp").split("*/")[0].strip("/* \n") + "\n"
lzo = "LZO is copyright (C) 1996 to 2017 Markus Franz Xaver Johannes Oberhumer. All rights reserved.\nLicensed under the GNU GPL, version 2 or later.\n"
json_h = read(f"{ext}/tinygltf/tinygltf/json.hpp").split("*/")[0].strip("/* \n") + "\n"

# Name, what it does or who made it, the license in a few words, the text, and the folders in Externals it stands for.
parts = [
    ("PokeDaisy", "By Lidor Itzhari. The Dolphin module and the second screen are based on it.", GPL, None, []),
    ("BlastEm", "By Michael Pavone. Plays the Genesis games.", GPL + " or later", None, []),
    ("mGBA", "By Jeffrey Pfau. Plays the Sonic Advance games.", "Mozilla Public License 2.0", read(f"{root}/third_party/mgba/LICENSE"), []),
    ("Dolphin", "By the Dolphin Emulator Project. Plays the garden.", "GNU GPL, version 2 or later", read(f"{dolphin}/COPYING"), []),
    ("Droid Sans", "By Google. The fonts Dolphin gives the garden.", "Apache License 2.0", read(f"{dolphin}/Data/Sys/GC/font-licenses.txt"), []),
    ("Kotlin", "By JetBrains. The app is written in it.", "Apache License 2.0", "Copyright 2010-2025 JetBrains s.r.o. and Kotlin Programming Language contributors\n\n" + apache, []),
    ("LLVM libc++", "Part of the Android NDK.", "Apache License 2.0 with LLVM exceptions", llvm, []),
    ("libchdr", "In BlastEm.", "BSD 3-Clause", read(f"{blastem}/libchdr/LICENSE.txt"), []),
    ("zlib", "In BlastEm.", "zlib License", read(f"{blastem}/zlib/LICENSE"), []),
    ("LZMA SDK", "By Igor Pavlov. In BlastEm.", "Public domain", "LzmaDec.c, by Igor Pavlov, is in the public domain.\n", []),
    ("bzip2", "In Dolphin.", "bzip2 License", f"{ext}/bzip2/bzip2/LICENSE", ["bzip2"]),
    ("cpp-optparse", "In Dolphin.", "MIT License", f"{ext}/cpp-optparse/cpp-optparse/LICENSE", ["cpp-optparse"]),
    ("curl", "In Dolphin.", "curl License", f"{ext}/curl/curl/COPYING", ["curl"]),
    ("ENet", "In Dolphin.", "MIT License", f"{ext}/enet/enet/LICENSE", ["enet"]),
    ("expr", "In Dolphin.", "MIT License", f"{ext}/expr/LICENSE", ["expr"]),
    ("FatFs", "In Dolphin.", "BSD 1-Clause", f"{ext}/FatFs/LICENSE.txt", ["FatFs"]),
    ("fmt", "In Dolphin.", "MIT License", f"{ext}/fmt/fmt/LICENSE", ["fmt"]),
    ("FreeSurround", "By Christian Kothe. In Dolphin.", "GNU GPL, version 2 or later", kothe, ["FreeSurround"]),
    ("glslang", "In Dolphin.", "BSD, MIT, Apache and others", f"{ext}/glslang/glslang/LICENSE.txt", ["glslang"]),
    ("Dear ImGui", "In Dolphin.", "MIT License", f"{ext}/imgui/imgui/LICENSE.txt", ["imgui"]),
    ("ImPlot", "In Dolphin.", "MIT License", f"{ext}/implot/implot/LICENSE", ["implot"]),
    ("JSON for Modern C++", "By Niels Lohmann. In Dolphin.", "MIT License", json_h, []),
    ("libadrenotools", "In Dolphin.", "BSD 2-Clause", read(f"{ext}/libadrenotools/LICENSE") + "\n\nlinkernsbypass:\n\n" + read(f"{ext}/libadrenotools/lib/linkernsbypass/LICENSE"), ["libadrenotools"]),
    ("liblzma", "In Dolphin.", "Public domain", f"{ext}/liblzma/COPYING", ["liblzma"]),
    ("libspng", "In Dolphin.", "BSD 2-Clause", f"{ext}/libspng/libspng/LICENSE", ["libspng"]),
    ("LZ4", "In Dolphin.", "BSD 2-Clause", f"{ext}/lz4/lz4/lib/LICENSE", ["lz4"]),
    ("LZO", "By Markus Oberhumer. In Dolphin.", "GNU GPL, version 2 or later", lzo, ["LZO"]),
    ("Mbed TLS", "In Dolphin.", "Apache License 2.0", f"{ext}/mbedtls/LICENSE", ["mbedtls"]),
    ("minizip-ng", "In Dolphin.", "zlib License", f"{ext}/minizip-ng/minizip-ng/LICENSE", ["minizip-ng"]),
    ("PicoJSON", "In Dolphin.", "BSD 2-Clause", f"{ext}/picojson/LICENSE", ["picojson"]),
    ("pugixml", "In Dolphin.", "MIT License", f"{ext}/pugixml/pugixml/LICENSE.md", ["pugixml"]),
    ("SFML", "In Dolphin.", "zlib License", f"{ext}/SFML/SFML/license.md", ["SFML"]),
    ("tinygltf", "In Dolphin.", "MIT License", f"{ext}/tinygltf/tinygltf/LICENSE", ["tinygltf"]),
    ("Vulkan Headers", "In Dolphin.", "Apache License 2.0 or MIT", read(f"{ext}/Vulkan-Headers/LICENSE.md") + "\n\n" + apache, ["Vulkan-Headers"]),
    ("Vulkan Memory Allocator", "In Dolphin.", "MIT License", f"{ext}/VulkanMemoryAllocator/LICENSE.txt", ["VulkanMemoryAllocator"]),
    ("Watcher", "In Dolphin.", "MIT License", f"{ext}/watcher/watcher/license", ["watcher"]),
    ("xxHash", "In Dolphin.", "BSD 2-Clause", f"{ext}/xxhash/xxHash/LICENSE", ["xxhash"]),
    ("zlib-ng", "In Dolphin.", "zlib License", f"{ext}/zlib-ng/zlib-ng/LICENSE.md", ["zlib-ng"]),
    ("Zstandard", "In Dolphin.", "BSD 3-Clause", f"{ext}/zstd/zstd/LICENSE", ["zstd"]),
]
deps = subprocess.run([f"{sdk}/cmake/3.31.6/bin/ninja", "-t", "deps"], cwd=f"{root}/build/garden/arm64-v8a", capture_output=True, text=True).stdout
used = set(re.findall(r"Externals/([\w-]+)", deps))
missing = used - {folder for p in parts for folder in p[4]}
if not used or missing: sys.exit(f"libraries without a license here: {missing or 'no build to look at'}")

os.makedirs(out, exist_ok=True)
for old in os.listdir(out): os.remove(f"{out}/{old}")
open(f"{out}/gpl-3.txt", "w").write(read(f"{root}/LICENSE"))
index = []
for name, says, title, text, _ in parts:
    file = "gpl-3.txt"
    if text:
        file = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-") + ".txt"
        open(f"{out}/{file}", "w").write(text if "\n" in text else read(text))
    index.append({"name": name, "says": says, "license": title, "file": file})
json.dump(index, open(f"{out}/index.json", "w"), indent=1, ensure_ascii=False)
print(len(index), "parts")
