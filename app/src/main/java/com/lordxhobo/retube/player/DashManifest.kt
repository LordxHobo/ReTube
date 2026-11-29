package com.lordxhobo.retube.player

/**
 * Writes a DASH manifest for YouTube's on-demand formats, so ExoPlayer can switch qualities on
 * its own ("Auto") and still let us pin one.
 */
object DashManifest {

    fun build(durationSec: Long, formats: List<Format>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<MPD xmlns="urn:mpeg:dash:schema:mpd:2011" profiles="urn:mpeg:dash:profile:isoff-on-demand:2011" """)
        sb.append("""type="static" minBufferTime="PT1.500S" mediaPresentationDuration="PT${durationSec.coerceAtLeast(1)}S">""")
        sb.append("<Period>")
        var setId = 0
        // ExoPlayer can only switch between tracks of one codec, so group by mime + codec family + HDR.
        val groups = formats.groupBy { Triple(it.mime, family(it.codecs), it.hdr) }
        for ((key, list) in groups) {
            val (mime, _, _) = key
            val audio = list.first().isAudio
            sb.append("""<AdaptationSet id="${setId++}" mimeType="$mime" subsegmentAlignment="true"""")
            if (audio) sb.append(""" lang="und"""")
            sb.append(">")
            if (!audio) sb.append("""<Role schemeIdUri="urn:mpeg:dash:role:2011" value="main"/>""")
            for (f in list.sortedBy { it.bitrate }) {
                sb.append("""<Representation id="${f.itag}" codecs="${esc(f.codecs)}" bandwidth="${f.bitrate.coerceAtLeast(1)}"""")
                if (audio) {
                    if (f.sampleRate > 0) sb.append(""" audioSamplingRate="${f.sampleRate}"""")
                    sb.append(">")
                    sb.append("""<AudioChannelConfiguration schemeIdUri="urn:mpeg:dash:23003:3:audio_channel_configuration:2011" value="${f.channels}"/>""")
                } else {
                    sb.append(""" width="${f.width}" height="${f.height}"""")
                    if (f.fps > 0) sb.append(""" frameRate="${f.fps}"""")
                    sb.append(">")
                }
                sb.append("<BaseURL>").append(esc(f.url)).append("</BaseURL>")
                sb.append("""<SegmentBase indexRange="${f.indexRange}"><Initialization range="${f.initRange}"/></SegmentBase>""")
                sb.append("</Representation>")
            }
            sb.append("</AdaptationSet>")
        }
        sb.append("</Period></MPD>")
        return sb.toString()
    }

    private fun family(codecs: String) = codecs.substringBefore('.').lowercase()

    private fun esc(s: String) = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
