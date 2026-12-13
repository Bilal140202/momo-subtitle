# Engine swap: M2M100 direct, with the RAM gate

Decided after the 0.8.0 evidence: the English hop invents names. M2M100-418M
translates any of its 100 languages to any other in one step, so it becomes the
primary engine for every pair it covers. The OPUS ja->en->hi hop stays as the
fallback for devices without the memory to run it.

## What was measured (not estimated)

- int8 encoder 284,068,198 B + int8 merged decoder 860,415,003 B = 1.14 GB.
- Speed on one CPU core: 11 output tokens in 4.3 s, 29 in 11.4 s (~0.4 s/token).
- Peak memory ~1.3-1.4 GB; ONNX Runtime's normal graph optimisation could not
  even load the decoder inside 1.9 GB, so the app must budget for the whole
  model resident, not just the file size.
- Quality on the three test lines, direct vs the hop: the hop invents a place
  name and loses the geography on line 2; M2M100 keeps both.

## The tokenizer trap

`facebook/m2m100_418M`'s `sentencepiece.bpe.model` and the HF `tokenizer.json`
do NOT share an id order. Encoding with the spm file and feeding those ids
produces fluent multilingual garbage. The model's own vocab order lives in
`tokenizer.json` (`model.vocab`, token -> id). Everything must be encoded and
decoded against that order.

Assets to ship beside the model (generated from `tokenizer.json`):

- `vocab_by_id.tsv` 1,945,593 B - `id<TAB>piece` for all 128,112 ids.
- `merges.txt` 2,342,176 B - 231,277 BPE merges, one per line.

Special ids: pad 1, eos 2, unk 3, bos 0. Language tokens are 128004+ in the
order of the fairseq language list (en 128022, hi 128036, ja 128046).

Decoding starts from `[eos]`, the first generated token is forced to the target
language id, and ids >= 128000 must be dropped before detokenising.

## Steps

1. `M2m100Models.kt`: one model bundle (encoder, merged decoder, vocab, merges)
   on a new release tag, SHA-256 pinned like the OPUS files.
2. `BpeTokenizer.kt`: BPE over `vocab_by_id.tsv` + `merges.txt`, with the
   language-token prefix and the special-token rules above.
3. `M2m100Translator.kt`: encoder once per line, greedy decode, pad masked,
   target language forced, early stop on eos.
4. Engine selection in `Translation.kt`: M2M100 when the device has the memory,
   OPUS hop when it does not, and one plain sentence to the user saying which
   engine they got and why.
5. RAM gate: read `ActivityManager.MemoryInfo.totalMem` (and `availMem`) against
   a threshold measured on the emulator, not guessed.
6. Download stays in `TranslationModelStore`: resumable `.part`, progress, then
   SHA-256. 1.14 GB needs the progress bar to be honest and the resume to work.
7. `TranslationTest` asserts the same three lines, and the artifact records the
   engine name so the before/after is visible.

## ASR confidence flag

whisper.cpp already computes `no_speech_prob` and `avg_logprobs` per segment,
but `WhisperJni.transcribeWav` returns only startMs/endMs/text, so the app
cannot tell a confident line from a hallucinated one. Add `noSpeechProb` and a
mean token probability to the segment JSON, carry them on the subtitle line, and
mark low-confidence lines in the editor instead of letting them become fluent
Hindi. Cheap, and it addresses the third line directly.
