# The pinned host generator keeps every async worker's future until the end.
# Even a small concurrency cap retains hundreds of thread stacks on Linux.
# Compile inline so the next glslc fork never inherits that growing footprint.
set(generator "ggml/src/ggml-vulkan/vulkan-shaders/vulkan-shaders-gen.cpp")
file(READ "${generator}" source)
set(dispatch "compiles.push_back(std::async(string_to_spv_func, _name, in_fname, defines, fp16, coopmat, coopmat2, f16acc));")
set(inline_compile [=[const auto previous_count = shader_fnames.size();
    string_to_spv_func(_name, in_fname, defines, fp16, coopmat, coopmat2, f16acc);
    if (shader_fnames.size() != previous_count + 1) {
        std::cerr << "Failed to generate shader " << _name << std::endl;
        std::exit(EXIT_FAILURE);
    }]=])
string(REPLACE "${dispatch}" "${inline_compile}" patched "${source}")
if(NOT patched STREQUAL source)
    file(WRITE "${generator}" "${patched}")
else()
    string(FIND "${source}" "${inline_compile}" applied)
    if(applied EQUAL -1)
        message(FATAL_ERROR "Pinned Vulkan shader generator dispatch changed")
    endif()
endif()
