# The pinned host generator starts up to 16 concurrent shells and compilers.
# Constrained Android builders can exhaust their process allowance and emit
# partial shader tables. Limit the generator itself, independently of Ninja.
set(generator "ggml/src/ggml-vulkan/vulkan-shaders/vulkan-shaders-gen.cpp")
file(READ "${generator}" source)
string(REPLACE "uint32_t N = 16;" "uint32_t N = 2;" limited "${source}")
if(NOT limited STREQUAL source)
    file(WRITE "${generator}" "${limited}")
elseif(NOT source MATCHES "uint32_t N = 2;")
    message(FATAL_ERROR "Pinned Vulkan shader generator concurrency setting changed")
endif()
