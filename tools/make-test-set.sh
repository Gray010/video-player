#!/usr/bin/env bash
# Builds Aether's test set: short clips in many codecs, containers, audio formats and subtitle
# types, all generated from ffmpeg's built-in test patterns, so the set is free to share.
# Usage: tools/make-test-set.sh [out-dir]   (needs ffmpeg with x264, x265, vpx, aom/svtav1, theora)
set -uo pipefail
out="${1:-aether-test-set}"
mkdir -p "$out"
cd "$out"
D=20 # seconds per clip
V="testsrc2=size=1280x720:rate=30:duration=$D"
A="sine=frequency=440:sample_rate=48000:duration=$D"
ok=(); failed=()

clip() { # name, ffmpeg args...
  local name="$1"; shift
  if ffmpeg -hide_banner -loglevel error -y "$@" "$name"; then ok+=("$name"); else failed+=("$name"); rm -f "$name"; fi
}

cat > subs.srt <<'SRT'
1
00:00:01,000 --> 00:00:05,000
Plain SRT subtitle, line one
and line two

2
00:00:06,000 --> 00:00:10,000
<i>Italic</i> and <b>bold</b> tags

3
00:00:12,000 --> 00:00:18,000
Ünïcödé · 日本語 · العربية · emoji ok?
SRT
cat > subs.ass <<'ASS'
[Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV
Style: Default,Sans,48,&H00FFFFFF,&H00000000,&H64000000,0,0,1,3,1,2,40,40,40
Style: Top,Sans,40,&H0000FFFF,&H00000000,&H64000000,1,0,1,3,1,8,40,40,40

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:01.00,0:00:06.00,Default,,0,0,0,,Styled ASS subtitle at the bottom
Dialogue: 0,0:00:03.00,0:00:09.00,Top,,0,0,0,,Yellow bold line at the top
Dialogue: 0,0:00:10.00,0:00:16.00,Default,,0,0,0,,{\pos(640,360)\fad(500,500)}Positioned and fading
ASS
cp subs.srt "01 h264 aac.srt" # external subtitle with the same name as its video

# Video codecs and containers
clip "01 h264 aac.mp4"            -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest
clip "02 hevc 8bit.mkv"           -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx265 -preset fast -pix_fmt yuv420p -c:a aac -shortest
clip "03 hevc 10bit.mkv"          -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx265 -preset fast -pix_fmt yuv420p10le -c:a aac -shortest
clip "04 vp9 opus.webm"           -f lavfi -i "$V" -f lavfi -i "$A" -c:v libvpx-vp9 -deadline realtime -cpu-used 8 -b:v 1M -c:a libopus -shortest
clip "05 av1 opus.mkv"            -f lavfi -i "$V" -f lavfi -i "$A" -c:v libsvtav1 -preset 10 -c:a libopus -shortest
[ -f "05 av1 opus.mkv" ] || clip "05 av1 opus.mkv" -f lavfi -i "$V" -f lavfi -i "$A" -c:v libaom-av1 -cpu-used 8 -b:v 1M -c:a libopus -shortest
clip "06 mpeg2 mp2.ts"            -f lavfi -i "$V" -f lavfi -i "$A" -c:v mpeg2video -b:v 4M -c:a mp2 -shortest
clip "07 mpeg4 xvid mp3.avi"      -f lavfi -i "$V" -f lavfi -i "$A" -c:v mpeg4 -vtag xvid -q:v 4 -c:a libmp3lame -shortest
clip "08 wmv2 wma.wmv"            -f lavfi -i "$V" -f lavfi -i "$A" -c:v wmv2 -b:v 2M -c:a wmav2 -shortest
clip "09 flv h264.flv"            -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest
clip "10 theora vorbis.ogv"       -f lavfi -i "$V" -f lavfi -i "$A" -c:v libtheora -q:v 6 -c:a libvorbis -shortest
clip "11 mjpeg pcm.mov"           -f lavfi -i "$V" -f lavfi -i "$A" -c:v mjpeg -q:v 5 -c:a pcm_s16le -shortest
clip "12 h263 amr.3gp"            -f lavfi -i "testsrc2=size=352x288:rate=15:duration=$D" -f lavfi -i "sine=frequency=440:sample_rate=8000:duration=$D" -c:v h263 -c:a libopencore_amrnb -ar 8000 -ac 1 -shortest
clip "13 vp8 vorbis.webm"         -f lavfi -i "$V" -f lavfi -i "$A" -c:v libvpx -deadline realtime -cpu-used 8 -b:v 1M -c:a libvorbis -shortest

# Sizes, frame rates, shapes
clip "20 4k hevc 60fps.mkv"       -f lavfi -i "testsrc2=size=3840x2160:rate=60:duration=10" -f lavfi -i "$A" -c:v libx265 -preset ultrafast -pix_fmt yuv420p -c:a aac -shortest
clip "21 portrait 1080x1920.mp4"  -f lavfi -i "testsrc2=size=1080x1920:rate=30:duration=$D" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -shortest
clip "22 1080p 120fps.mp4"        -f lavfi -i "testsrc2=size=1920x1080:rate=120:duration=10" -c:v libx264 -preset veryfast -pix_fmt yuv420p -an
clip "23 hdr10 hevc.mkv"          -f lavfi -i "$V" -c:v libx265 -preset fast -pix_fmt yuv420p10le \
  -x265-params "colorprim=bt2020:transfer=smpte2084:colormatrix=bt2020nc:master-display=G(13250,34500)B(7500,3000)R(34000,16000)WP(15635,16450)L(10000000,1):max-cll=1000,400" -an
clip "24 rotated 90 metadata.mp4" -f lavfi -i "$V" -c:v libx264 -preset veryfast -pix_fmt yuv420p -an -metadata:s:v:0 rotate=90
clip "25 anamorphic sar 4-3.mkv"  -f lavfi -i "testsrc2=size=720x576:rate=25:duration=$D" -c:v libx264 -preset veryfast -pix_fmt yuv420p -vf setsar=16/11 -an

# Audio formats and tracks
clip "30 ac3 5.1.mkv"             -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a ac3 -ac 6 -shortest
clip "31 eac3.mkv"                -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a eac3 -ac 6 -shortest
clip "32 dts.mkv"                 -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a dca -strict -2 -ac 2 -shortest
clip "33 flac.mkv"                -f lavfi -i "$V" -f lavfi -i "$A" -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a flac -shortest
clip "34 two audio tracks.mkv"    -f lavfi -i "$V" -f lavfi -i "$A" -f lavfi -i "sine=frequency=880:sample_rate=48000:duration=$D" \
  -map 0 -map 1 -map 2 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:a aac -metadata:s:a:0 language=eng -metadata:s:a:0 title="440 Hz" \
  -metadata:s:a:1 language=jpn -metadata:s:a:1 title="880 Hz" -shortest

# Subtitles inside the file
clip "40 embedded srt.mkv"        -f lavfi -i "$V" -i subs.srt -map 0 -map 1 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:s srt -metadata:s:s:0 language=eng
clip "41 embedded ass.mkv"        -f lavfi -i "$V" -i subs.ass -map 0 -map 1 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:s ass -metadata:s:s:0 language=eng
clip "42 mov_text subs.mp4"       -f lavfi -i "$V" -i subs.srt -map 0 -map 1 -c:v libx264 -preset veryfast -pix_fmt yuv420p -c:s mov_text -metadata:s:s:0 language=eng
clip "43 two subtitle tracks.mkv" -f lavfi -i "$V" -i subs.srt -i subs.ass -map 0 -map 1 -map 2 -c:v libx264 -preset veryfast -pix_fmt yuv420p \
  -c:s:0 srt -metadata:s:s:0 language=eng -c:s:1 ass -metadata:s:s:1 language=fra

# Tricky files
clip "50 variable frame rate.mkv" -f lavfi -i "$V" -c:v libx264 -preset veryfast -pix_fmt yuv420p -vf "select='not(mod(n\,3))+lt(t\,5)'" -fps_mode vfr -an
clip "51 no audio.mp4"            -f lavfi -i "$V" -c:v libx264 -preset veryfast -pix_fmt yuv420p -an
clip "52 long gop seek test.mp4"  -f lavfi -i "testsrc2=size=1280x720:rate=30:duration=120" -c:v libx264 -preset veryfast -pix_fmt yuv420p -g 600 -an

cat > README.txt <<TXT
Aether test set. Every clip is generated from ffmpeg test patterns (public domain).
Copy the folder to the phone and open it in Aether > Files.

Check on each clip: it plays, seeks, the engine chip shows a sensible pick, sound plays,
and subtitles show and can be switched (CC button). "01 h264 aac.srt" is an external
subtitle for clip 01: load it with CC > Load from file.

Made: ${ok[*]}
TXT
[ ${#failed[@]} -eq 0 ] || echo "Skipped (encoder missing): ${failed[*]}" | tee -a README.txt
rm -f subs.ass
echo "Done: ${#ok[@]} clips in $out"
