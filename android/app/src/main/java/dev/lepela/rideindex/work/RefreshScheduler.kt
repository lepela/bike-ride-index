package dev.lepela.rideindex.work

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * 게시 직후(07:02, 17:32 KST)에 1회씩 갱신하고, 그 밖에는 1시간마다 갱신한다.
 *
 * - 네트워크 조건을 걸지 않는다. 오프라인이어도 작업이 돌아 위젯을 다시 그려야
 *   날짜가 바뀐 뒤 「어제 값」 표시가 붙는다(받기 실패는 작업 안에서 처리한다).
 * - 고정 시각마다 작업 이름을 따로 둔다. 실행 중인 작업이 같은 이름을 REPLACE 하면 자기 자신이 취소된다.
 *   예약은 KEEP 으로 보충하므로 실행 중이거나 대기 중인 작업은 건드리지 않는다.
 */
object RefreshScheduler {
    private val KST: ZoneId = ZoneId.of("Asia/Seoul")
    val FIXED: List<LocalTime> = listOf(LocalTime.of(7, 2), LocalTime.of(17, 32))
    private const val PERIODIC = "refresh-periodic"
    private const val NOW = "refresh-now"

    private fun nameFor(t: LocalTime) = "refresh-%02d%02d".format(t.hour, t.minute)

    /** now 보다 뒤인 가장 가까운 at 시각. */
    fun nextRunAt(now: LocalDateTime, at: LocalTime): LocalDateTime {
        val today = now.toLocalDate().atTime(at)
        return if (today.isAfter(now)) today else today.plusDays(1)
    }

    /** now 보다 뒤인 가장 가까운 고정 갱신 시각. */
    fun nextRun(now: LocalDateTime): LocalDateTime = FIXED.map { nextRunAt(now, it) }.min()

    /** 고정 시각 작업이 없으면 예약한다(KEEP). 실행 중인 작업을 취소하지 않는다. */
    fun ensureFixed(context: Context) {
        val now = LocalDateTime.now(KST)
        val wm = WorkManager.getInstance(context)
        for (t in FIXED) {
            val delay = Duration.between(now, nextRunAt(now, t)).toMillis().coerceAtLeast(0)
            val req = OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
            wm.enqueueUniqueWork(nameFor(t), ExistingWorkPolicy.KEEP, req)
        }
    }

    fun scheduleAll(context: Context) {
        ensureFixed(context)
        val periodic = PeriodicWorkRequestBuilder<RefreshWorker>(1, TimeUnit.HOURS).build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, periodic)
    }

    /**
     * 위젯 탭·앱 화면에서 바로 갱신. setExpedited 는 쓰지 않는다
     * (Android 8~11 에서 getForegroundInfo 구현을 요구한다).
     */
    fun refreshNow(context: Context) {
        val req = OneTimeWorkRequestBuilder<RefreshWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, req)
    }
}
