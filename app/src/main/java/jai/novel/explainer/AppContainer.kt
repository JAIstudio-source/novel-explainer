package jai.novel.explainer

import android.content.Context
import jai.novel.explainer.core.database.AppDatabase
import jai.novel.explainer.core.database.VoiceEngineType
import jai.novel.explainer.core.prefs.ReaderSettings
import jai.novel.explainer.core.prefs.ReadingProgressStore
import jai.novel.explainer.core.prefs.UserPreferences
import jai.novel.explainer.core.quota.UsageQuotaManager
import jai.novel.explainer.core.security.KeystoreSecretStore
import jai.novel.explainer.data.BookRepository
import jai.novel.explainer.data.ExplanationBackupManager
import jai.novel.explainer.data.ai.GeminiClient
import jai.novel.explainer.data.ai.NovelAnalyzer
import jai.novel.explainer.data.crawler.CrawlerHttpClient
import jai.novel.explainer.data.crawler.CustomSourceStore
import jai.novel.explainer.data.crawler.NovelDownloadManager
import jai.novel.explainer.data.crawler.NovelSourceRegistry
import jai.novel.explainer.data.tts.Chirp3HdVoiceEngine
import jai.novel.explainer.data.tts.KokoroModelManager
import jai.novel.explainer.data.tts.KokoroVoiceEngine
import jai.novel.explainer.data.tts.RealTimeTtsStreamer
import jai.novel.explainer.data.tts.SherpaLocalVoiceEngine
import jai.novel.explainer.data.tts.VoiceEngine
import jai.novel.explainer.media.PlayerController
import jai.novel.explainer.work.PreparationProgressStore
import kotlinx.coroutines.flow.first

class AppContainer(context: Context) {
    val database: AppDatabase = AppDatabase.getInstance(context)
    val secretStore: KeystoreSecretStore = KeystoreSecretStore(context)
    val preferences: UserPreferences = UserPreferences(context)
    val readingProgressStore: ReadingProgressStore = ReadingProgressStore(context)
    val quotaManager: UsageQuotaManager = UsageQuotaManager(database.usageCounterDao())
    val geminiClient: GeminiClient = GeminiClient(quotaManager)
    val novelAnalyzer: NovelAnalyzer = NovelAnalyzer(database, geminiClient)
    val bookRepository: BookRepository = BookRepository(context, database)
    val backupManager: ExplanationBackupManager = ExplanationBackupManager(context, database)
    val kokoroModelManager: KokoroModelManager = KokoroModelManager(context)
    // Single cached ONNX engine instance so the ~345MB model loads ONCE instead of per batch
    val sherpaLocalEngine: SherpaLocalVoiceEngine = SherpaLocalVoiceEngine(
        modelManager = kokoroModelManager,
        modelIdProvider = { preferences.settingsFlow.first().kokoroModelId },
        defaultVoiceIdProvider = {
            val s = preferences.settingsFlow.first()
            if (jai.novel.explainer.data.tts.VoiceCatalog.isSupertonicModel(s.kokoroModelId)) {
                s.supertonicVoiceId
            } else {
                s.kokoroVoiceId
            }
        },
        synthesisSpeedProvider = { preferences.settingsFlow.first().synthesisSpeed },
        threadsProvider = { preferences.settingsFlow.first().ttsThreads },
        providerProvider = { preferences.settingsFlow.first().ttsProvider }
    )
    val progressStore: PreparationProgressStore = PreparationProgressStore()
    val realTimeTtsStreamer: RealTimeTtsStreamer = RealTimeTtsStreamer(context, sherpaLocalEngine)
    val playerController: PlayerController = PlayerController(context)
    val crawlerHttpClient: CrawlerHttpClient = CrawlerHttpClient()
    val customSourceStore: CustomSourceStore = CustomSourceStore(context)
    val novelSourceRegistry: NovelSourceRegistry = NovelSourceRegistry(crawlerHttpClient, customSourceStore)
    val novelDownloadManager: NovelDownloadManager = NovelDownloadManager(
        context = context,
        db = database,
        http = crawlerHttpClient,
        registry = novelSourceRegistry
    )

    fun voiceEngine(type: VoiceEngineType, settings: ReaderSettings): VoiceEngine {
        return when (type) {
            VoiceEngineType.KOKORO_ON_DEVICE -> sherpaLocalEngine
            VoiceEngineType.REMOTE_GPU -> KokoroVoiceEngine(
                endpointProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_KOKORO_ENDPOINT) },
                tokenProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_REMOTE_GPU_TOKEN) },
                synthesisSpeedProvider = { preferences.settingsFlow.first().synthesisSpeed },
                defaultVoiceId = settings.kokoroVoiceId
            )
            VoiceEngineType.CHIRP_3_HD -> Chirp3HdVoiceEngine(
                apiKeyProvider = { secretStore.getSecret(KeystoreSecretStore.KEY_CHIRP_API) },
                quotaManager = quotaManager,
                defaultVoiceName = settings.chirpVoiceName,
                synthesisSpeedProvider = { preferences.settingsFlow.first().synthesisSpeed }
            )
        }
    }
}
