
/* Host stand-in for momo_jni.c: same whisper parameters, so a transcript measured
   here is the transcript the app would produce for the same chunk. */
#include "whisper.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int load_wav_mono_16k(const char *path, float **out, int *out_n) {
    FILE *f = fopen(path, "rb");
    if (!f) return -1;
    unsigned char hdr[44];
    if (fread(hdr, 1, 44, f) != 44) { fclose(f); return -1; }
    int channels = hdr[22] | (hdr[23] << 8);
    int rate = hdr[24] | (hdr[25] << 8) | (hdr[26] << 16) | (hdr[27] << 24);
    int bits = hdr[34] | (hdr[35] << 8);
    if (channels != 1 || rate != 16000 || bits != 16) { fclose(f); return -3; }
    fseek(f, 0, SEEK_END);
    long size = ftell(f);
    fseek(f, 44, SEEK_SET);
    long n = (size - 44) / 2;
    short *pcm = malloc(n * sizeof(short));
    if (fread(pcm, sizeof(short), n, f) != (size_t)n) { fclose(f); free(pcm); return -1; }
    fclose(f);
    float *s = malloc(n * sizeof(float));
    for (long i = 0; i < n; i++) s[i] = pcm[i] / 32768.0f;
    free(pcm);
    *out = s; *out_n = (int)n;
    return 0;
}

int main(int argc, char **argv) {
    if (argc < 4) { fprintf(stderr, "usage: hostwhisper model.bin audio.wav lang [threads]\n"); return 2; }
    const char *model = argv[1], *wav = argv[2], *lang = argv[3];
    int threads = argc > 4 ? atoi(argv[4]) : 1;

    struct whisper_context_params cparams = whisper_context_default_params();
    cparams.use_gpu = false;
    struct whisper_context *ctx = whisper_init_from_file_with_params(model, cparams);
    if (!ctx) { fprintf(stderr, "model load failed: %s\n", model); return 1; }

    float *samples = NULL; int n_samples = 0;
    int rc = load_wav_mono_16k(wav, &samples, &n_samples);
    if (rc != 0) { fprintf(stderr, "wav read failed (%d): %s\n", rc, wav); return 1; }

    struct whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.n_threads = threads;
    params.translate = (getenv("HW_TRANSLATE") && atoi(getenv("HW_TRANSLATE"))) ? 1 : 0;
    params.language = (lang && lang[0]) ? lang : "auto";
    params.print_progress = 0;
    params.print_special = 0;
    params.print_realtime = 0;
    params.print_timestamps = 0;
    params.no_context = 1;
    params.single_segment = 0;

    for (int li = 0; li < 6; li++) {
        const char *codes[6] = {"en","hi","ur","ar","ja","ko"};
        fprintf(stderr, "lang_token[%s]=%d ", codes[li], (int)whisper_token_lang(ctx, whisper_lang_id(codes[li])));
    }
    fprintf(stderr, "\n");
    fprintf(stderr, "multilingual=%d translate_param=%d lang_param=%s\n",
            whisper_is_multilingual(ctx), (int)params.translate, params.language);
    if (whisper_full(ctx, params, samples, n_samples) != 0) {
        fprintf(stderr, "whisper_full failed\n");
        return 1;
    }
    int lang_id = whisper_full_lang_id(ctx);
    printf("{\"language\":\"%s\",\"segments\":[", whisper_lang_str(lang_id) ? whisper_lang_str(lang_id) : "unknown");
    int n = whisper_full_n_segments(ctx);
    for (int i = 0; i < n; i++) {
        printf("%s{\"startMs\":%lld,\"endMs\":%lld,\"text\":\"",
               i ? "," : "",
               (long long)(whisper_full_get_segment_t0(ctx, i) * 10),
               (long long)(whisper_full_get_segment_t1(ctx, i) * 10));
        const char *t = whisper_full_get_segment_text(ctx, i);
        for (const char *p = t; *p; p++) {
            if (*p == '"' || *p == '\\') printf("\\%c", *p);
            else if ((unsigned char)*p == '\n') printf("\\n");
            else putchar(*p);
        }
        printf("\"}");
    }
    printf("]}\n");
    free(samples);
    whisper_free(ctx);
    return 0;
}
