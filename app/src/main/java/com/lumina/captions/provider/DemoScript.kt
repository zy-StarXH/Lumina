package com.lumina.captions.provider

/** Deterministic bilingual script used only by the clearly-labelled offline demo providers. */
object DemoScript {
    data class Line(val source: String, val translation: String)

    val japanese: List<Line> = listOf(
        Line("こんにちは、今日も一緒に頑張りましょう。", "你好，今天也一起加油吧。"),
        Line("この動画の内容はとても面白いですね。", "这个视频的内容非常有趣呢。"),
        Line("次の場面で、主人公は新しい選択をします。", "在下一个场景中，主角做出了新的选择。"),
        Line("少し待ってください。すぐに戻ります。", "请稍等一下，我马上回来。"),
        Line("字幕はリアルタイムで翻訳されています。", "字幕正在实时翻译中。"),
        Line("ここが一番大切なポイントです。", "这是最关键的一点。"),
        Line("一緒に考えてみましょう。", "让我们一起来思考吧。"),
        Line("昨日の出来事をまだ覚えていますか。", "你还记得昨天发生的事吗？"),
        Line("雨が上がったら、公園へ行きましょう。", "雨停之后，我们去公园吧。"),
        Line("ご視聴ありがとうございました。また次回お会いしましょう。", "感谢观看，我们下次再见。"),
    )

    val english: List<Line> = listOf(
        Line("Hello everyone, welcome back to the channel.", "大家好，欢迎回到频道。"),
        Line("Today we are going to explore something amazing.", "今天我们要探索一些令人惊叹的东西。"),
        Line("Let's take a closer look at this scene.", "让我们仔细看看这个场景。"),
        Line("This is the most important part of the story.", "这是故事中最重要的部分。"),
        Line("The subtitles are being translated in real time.", "字幕正在实时翻译中。"),
        Line("Thank you for watching, and see you next time.", "感谢观看，我们下次再见。"),
        Line("Please wait a moment, I will be right back.", "请稍等一下，我马上回来。"),
        Line("What do you think about this idea?", "你对这个想法怎么看？"),
    )

    /** Maps source sentences to Chinese for the demo translator. */
    val dictionary: Map<String, String> = (japanese + english).associate { it.source to it.translation }

    fun linesFor(sourceLanguage: String): List<Line> = when (sourceLanguage) {
        "en" -> english
        else -> japanese
    }

    fun detectedLanguage(sourceLanguage: String): String = when (sourceLanguage) {
        "en" -> "en"
        "ja" -> "ja"
        "auto" -> "ja"
        else -> sourceLanguage
    }
}
