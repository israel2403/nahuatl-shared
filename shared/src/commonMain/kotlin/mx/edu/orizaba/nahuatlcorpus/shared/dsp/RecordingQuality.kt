package mx.edu.orizaba.nahuatlcorpus.shared.dsp

/** Quality label shown on the review screen ("Calidad óptima", …). */
public enum class RecordingQuality {
    /** Peak between −12 and −1 dBFS, no clipping, clear speech. */
    OPTIMAL,

    /** Usable, but quieter than ideal (peak between −30 and −12 dBFS). */
    ACCEPTABLE,

    /** Peak below −30 dBFS: ask the contributor to get closer. */
    LOW_VOLUME,

    /** Samples at full scale: ask the contributor to move away. */
    CLIPPED,

    /** Background noise close to the voice level (SNR below 10 dB). */
    NOISY,

    /** Less than 0.3 s of speech. */
    TOO_SHORT,

    /** No usable signal (peak below −50 dBFS). Cannot be confirmed. */
    SILENT,
    ;

    /** Whether a take with this quality may be confirmed. */
    public val canConfirm: Boolean get() = this != SILENT

    public companion object {
        private const val SILENT_DB = -50.0
        private const val LOW_DB = -30.0
        private const val OPTIMAL_DB = -12.0
        private const val MAX_CLIPPED_RATIO = 0.001
        private const val NOISY_SNR_DB = 10.0
        private const val MIN_SPEECH_MS = 300L

        /** Classifies a take from its [metrics]; the first matching problem wins. */
        public fun of(metrics: AudioMetrics): RecordingQuality = when {
            metrics.peakDbfs < SILENT_DB -> SILENT
            metrics.speechMs < MIN_SPEECH_MS -> TOO_SHORT
            metrics.clippedRatio > MAX_CLIPPED_RATIO -> CLIPPED
            metrics.peakDbfs < LOW_DB -> LOW_VOLUME
            metrics.snrDb < NOISY_SNR_DB -> NOISY
            metrics.peakDbfs < OPTIMAL_DB -> ACCEPTABLE
            else -> OPTIMAL
        }
    }
}
