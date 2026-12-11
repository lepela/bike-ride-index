package dev.lepela.rideindex.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dev.lepela.rideindex.data.DeviceCalculator
import dev.lepela.rideindex.data.PagesClient
import dev.lepela.rideindex.data.SettingsStore
import dev.lepela.rideindex.engine.loadRules
import dev.lepela.rideindex.widget.RideWidget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/**
 * 1) 온라인이면 Pages 의 latest.json·rules.json 을 받아 저장한다.
 *    오프라인이면 네트워크 호출을 건너뛰고, 연결되면 한 번 다시 하도록 예약한다.
 * 2) 오늘 슬롯이 빠져 있고 집·회사가 등록돼 있으면 기기에서 규칙 점수를 계산한다.
 * 3) 갱신 시각을 기록하고 위젯을 다시 그린다. 1·2가 실패하거나 작업이 취소돼도 3은 한다.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val store = SettingsStore(ctx)
        try {
            if (isOnline(ctx)) refresh(store) else RefreshScheduler.refreshWhenOnline(ctx)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 받기·계산 실패는 위젯 표시 규칙(어제 값)으로 처리한다.
        } finally {
            withContext(NonCancellable) {
                // 저장값이 바뀌어야 살아 있는 위젯 세션이 다시 그려지고, 날짜가 바뀐 뒤 「어제 값」이 붙는다.
                runCatching { store.touchRefreshedAt(System.currentTimeMillis()) }
                runCatching { RideWidget().updateAll(ctx) }
            }
            if (RefreshScheduler.isFixedRun(tags)) RefreshScheduler.ensureFixedLater(ctx)
            else RefreshScheduler.ensureFixed(ctx)
        }
        return Result.success()
    }

    private fun isOnline(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return true
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private suspend fun refresh(store: SettingsStore) {
        val snap = store.snapshot()
        val pages = PagesClient(snap.pagesUrl)

        val latest = pages.latest()?.also { store.setLastPublished(it) }
        pages.rules()?.let { json -> runCatching { loadRules(json) }.onSuccess { store.setCachedRules(json) } }

        val rulesJson = store.snapshot().cachedRules ?: store.bundledRules()
        val rules = runCatching { loadRules(rulesJson) }.getOrElse { loadRules(store.bundledRules()) }

        val today = LocalDate.now(ZoneId.of("Asia/Seoul")).toString()
        val published = latest ?: snap.lastPublished
        val haveToday = published?.slots?.count { it.date == today } ?: 0
        val home = snap.home
        val work = snap.work
        if (haveToday < 2 && home != null && work != null) {
            DeviceCalculator.fetchAndCompute(LocalDate.parse(today), home, work, rules)
                ?.let { store.setLastDevice(it) }
        }
    }
}
