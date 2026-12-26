#!/bin/sh
# Generate original, local HLS VOD samples with English WebVTT sidecars.
set -eu
cd "$(dirname "$0")/../app/src/debug/assets"
episode() {
    id=$1 background=$2 color=$3 pitch=$4 label=$5
    mkdir -p "$id"
    ffmpeg -loglevel error -y \
        -f lavfi -i "color=c=$background:s=640x360:r=24" \
        -f lavfi -i "color=c=$color:s=66x66:r=24" \
        -f lavfi -i "sine=f=$pitch:r=48000" \
        -filter_complex "overlay=x='287-248*cos(t*PI/4)':y='250-210*abs(sin(t*PI/2))'" \
        -af "volume='if(lt(mod(t,2),0.15),0.4,0)':eval=frame" \
        -t 16 -c:v libx264 -profile:v baseline -g 96 -sc_threshold 0 -c:a aac \
        -f hls -hls_time 4 -hls_playlist_type vod "$id/index.m3u8"
    cat > "$id/en.vtt" <<VTT
WEBVTT

00:00.000 --> 00:07.900
[$label tone] One bounce, two, three, four.

00:08.000 --> 00:15.900
[$label tone] Five, six, seven, eight!
VTT
}
episode sunrise 0x162a47 0xffb84c 440 Low
episode sunset 0x522552 0x72ecd3 660 High
