# Measuring transcription on this machine, without a phone

The app's transcription is whisper.cpp behind a JNI shim
(`native/whisper/jni/momo_jni.c`). This directory builds the same vendored
whisper on a Linux host and runs it with the same parameters, so a transcript
measured here is the transcript the app would produce for the same audio. It is
how the Hinglish findings below were measured, and it is the only before-and-after
we have while no Android device is available.

## Build

    cmake -S tools/whisper-host -B /tmp/whisper-host/build -DCMAKE_BUILD_TYPE=Release
    make -C /tmp/whisper-host/build -j1 hostwhisper

The CMakeLists points at `native/whisper/whisper` in this repo; adjust `WS` if
the tree moves. Models are downloaded from
`https://huggingface.co/ggerganov/whisper.cpp/resolve/main/` - the catalog in
`core/models` names the exact files and their digests.

## Run

    /tmp/whisper-host/build/hostwhisper ggml-base-q5_1.bin tools/whisper-host/hinglish-sample.wav auto 1

Arguments: model, wav (16 kHz mono 16-bit PCM), language (`auto`, `hi`, `en`...),
threads. Output is the same JSON shape the JNI returns.

## What it measured

Audio: `hinglish-sample.wav`, three sentences of Hindi with English words inside
them ("Aaj ki video mein hum baat karenge about the new update"), spoken by a
Hindi TTS voice. **Synthetic speech** - clean, no room noise, no music bed, no
code-switching inside a word. It is a lower bound, not a stand-in for a real
recording.

Source: "Aaj ki video mein hum baat karenge about the new update, aur main aapko
dikhaunga ki ise use kaise karna hai."

| model | language | transcript |
| --- | --- | --- |
| base-q5_1 (the default) | auto | "Today's video we will talk about the new update and I will show you how to use the ISC use." |
| base-q5_1 | hi | same as above - the Hindi is paraphrased into English, second sentence lost |
| small-q5_1 | hi | "आज की विडियो में हम बात करेंगे about the new update और मैं आपको दिखाूंगा की ISC use कैसे करना है." |

On pure Hindi audio, base-q5_1 produces Perso-Arabic script rather than
Devanagari. Confirmed with this harness and with stock whisper.cpp 1.7.4, and
with both the q5_1 and the full-precision base file, so it is the model at that
size rather than the build.

## Real human speech: FLEURS Hindi

Corpus: **FLEURS** (`google/fleurs`), config `hi_in`, split `dev`, clip
`10003386135529782184.wav`, converted to 16 kHz mono 16-bit PCM. Licence:
**CC-BY-4.0** (the FLEURS release). Ground truth from the corpus's own `dev.tsv`:

> मेजरकेन खाना, भूमध्य सागर में समान क्षेत्रों की तरह, रोटी, सब्जियों और मांस (विशेष रूप से सूअर का मांस) पर आधारित है, और जैतून के तेल का उपयोग करता है।

| model | language | transcript |
| --- | --- | --- |
| base-q5_1 (the default) | auto | "مجر کنگھانا مفو مدیساگر میں سمان شیطروں کی طرح روٹی سبجیوں اور ماز ... بیشے شروب سے سور کاماس پر آدارت ہے ... اور جیتون کی طیلکاوبی اکڈا ہے" - Perso-Arabic script |
| small-q5_1 | hi | "मेजर किन खाना भूम दिय सागर में समान शेटरों की तरा रोटी सबजींगो और मास, विशेश रूब से सुर का मास पर आदारित है, और जैटून के तेल का उप्योख करता है।" |

A second clip from the same corpus (`10028896103651079035.wav`, ground truth
"वैज्ञानिकों का मानना है कि ओसेलोट्स गंध के द्वारा जानवरों का पीछा करते और खाते हैं...")
came out of the same default model in **Latin script** instead:

> "Gyanikho ka manna hai ki ose lords kand ke dwara jahnwaro ka pichha karte aur khathe hai, je sunthe huye ki vezameen par kaha rahe hunne."

So on real speech the default model does not pick one wrong script - it picks a
different wrong script per clip, and the words are wrong in both. small-q5_1
keeps Devanagari and is closer, still with errors on proper nouns.

That second clip is not committed here (size); it is one line to fetch from the
same corpus and the transcript above is the whole of what it showed.
