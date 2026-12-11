package dev.lepela.rideindex.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * 게시 직후(07:02, 17:32 KST)에 1회씩 갱신하고, 그 밖에는 1시간마다 갱신한다.
 *
 * - 고정·주기 작업에는 네트워크 조건을 걸지 않는다. 오프라인이어도 위젯을 다시 그려야
 *   날짜가 바뀐 뒤 「어제 값」 표시가 붙는다. 오프라인이면 작업 안에서 네트워크 호출을 건너뛰고,
 *   연결되면 한 번 도는 작업(refresh-online)을 따로 건다.
 * - 고정 시각마다 작업 이름을 따로 둔다. 실행 중인 고정 작업은 자기 다음 회차를 KEEP 으로 걸 수 없으므로
 *   (자기 자신이 아직 미완료라 무시된다) 2분 뒤 도는 [EnsureFixedWorker] 가 대신 건다.
 */
object RefreshScheduler {
    private val KST: ZoneId = ZoneId.of("Asia/Seoul")
    val FIXED: List<LocalTime> = listOf(LocalTime.of(7, 2), LocalTime.of(17, 32))
    const val FIXED_TAG = "ride-index-fixed"
    const val MANUAL_TAG = "ride-index-manual"
    const val ONLINE_TAG = "ride-index-online"

    /** 갱신 작업이 할 일. */
    enum class Action {
        /** 네트워크로 받아 온다. */
        REFRESH,

        /** 오프라인: 받지 않고, 연결되면 한 번 도는 작업을 건다. */
        DEFER,

        /** 연결 복구 작업이 다시 오프라인을 만남: WorkManager 재시도(자기 재예약은 KEEP 에 무시된다). */
        RETRY,
    }

    /**
     * 인터넷을 쓸 수 있는지. NET_CAPABILITY_VALIDATED 는 요구하지 않는다
     * (VPN·구글 연결 확인을 막는 망에서도 실제 요청은 된다). 캡티브 포털만 제외한다.
     */
    fun usableInternet(hasInternet: Boolean, captivePortal: Boolean): Boolean = hasInternet && !captivePortal

    /** 작업 태그와 온라인 여부로 할 일을 정한다. 사용자가 누른 갱신은 판정과 상관없이 시도한다. */
    fun decide(tags: Set<String>, online: Boolean): Action = when {
        online || MANUAL_TAG in tags -> Action.REFRESH
        ONLINE_TAG in tags -> Action.RETRY
        else -> Action.DEFER
    }
    private const val PERIODIC = "refresh-periodic"
    private const val NOW = "refresh-now"
    private const val ONLINE = "refresh-online"
    private const val ENSURE = "ensure-fixed"

    private fun nameFor(t: LocalTime) = "refresh-%02d%02d".format(t.hour, t.minute)

    /** 작업 태그로 고정 시각 작업인지 판정한다. */
    fun isFixedRun(tags: Set<String>): Boolean = FIXED_TAG in tags

    /** now 보다 뒤인 가장 가까운 at 시각. */
    fun nextRunAt(now: LocalDateTime, at: LocalTime): LocalDateTime {
        val today = now.toLocalDate().atTime(at)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** now 보다 뒤인 가장 가까운 고정 갱신 시각. */
    fun nextRun(now: LocalDateTime): LocalDateTime = FIXED.map { nextRunAt(now, it) }.min()

    /** 고정 시각 작업이 없으면 예약한다(KEEP). 실행 중이거나 대기 중인 작업은 건드리지 않는다. */
    fun ensureFixed(context: Context) {
        val now = LocalDateTime.now(KST)
        val wm = WorkManager.getInstance(context)
        for (t in FIXED) {
            val delay = Duration.between(now, nextRunAt(now, t)).toMillis().coerceAtLeast(0)
            val req = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .addTag(FIXED_TAG)
                .build()
            wm.enqueueUniqueWork(nameFor(t), ExistingWorkPolicy.KEEP, req)
        }
    }

    /** 고정 작업이 끝난 뒤 다음 회차를 걸도록 2분 뒤 [EnsureFixedWorker] 를 예약한다. */
    fun ensureFixedLater(context: Context) {
        val req = OneTimeWorkRequestBuilder<EnsureFixedWorker>().setInitialDelay(2, TimeUnit.MINUTES).build()
        WorkManager.getInstance(context).enqueueUniqueWork(ENSURE, ExistingWorkPolicy.REPLACE, req)
    }

    fun scheduleAll(context: Context) {
        ensureFixed(context)
        val periodic = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
    }

    /** 오프라인으로 건너뛴 갱신을 연결되면 한 번 다시 한다. */
    fun refreshWhenOnline(context: Context) {
        val req = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(ONLINE_TAG)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(ONLINE, ExistingWorkPolicy.KEEP, req)
    }

    /**
     * 위젯 탭·앱 화면에서 바로 갱신. setExpedited 는 쓰지 않는다
     * (Android 8~11 에서 getForegroundInfo 구현을 요구한다).
     */
    fun refreshNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<RefreshWorker>().addTag(MANUAL_TAG).build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }
}

/** 고정 시각 작업이 끝난 뒤 다음 회차를 건다(갱신은 하지 않는다). */
class EnsureFixedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        RefreshScheduler.scheduleAll(applicationContext)
        return Result.success()
    }
}
