// libflac's build settings for mochy's decoder, written by hand in place of its cmake checks: little endian, no ogg, no simd
#define CPU_IS_BIG_ENDIAN 0
#define WORDS_BIGENDIAN 0
#define ENABLE_64_BIT_WORDS 0
#define FLAC__HAS_OGG 0
#define FLAC__HAS_X86INTRIN 0
#define FLAC__HAS_NEONINTRIN 0
#define FLAC__HAS_A64NEONINTRIN 0
#define HAVE_BSWAP16 1
#define HAVE_BSWAP32 1
#define HAVE_INTTYPES_H 1
#define HAVE_STDINT_H 1
#define HAVE_LROUND 1
#define HAVE_FSEEKO 1
#define HAVE_SYS_PARAM_H 1
#define PACKAGE_VERSION "1.5.0"
