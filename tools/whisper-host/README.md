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
