package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferences
import com.example.data.BridgeSettings
import com.example.data.ConfigParser
import com.example.data.EngineSupportLevel
import com.example.data.ParseResult
import com.example.data.TunnelDatabase
import com.example.data.TunnelProfile
import com.example.data.TunnelRepository
import com.example.proxy.BridgeRuntimeState
import com.example.proxy.BridgeStateHolder
import com.example.proxy.BridgeStatus
import com.example.proxy.CompanionVpnStatus
import com.example.proxy.DualBridgeService
import com.example.proxy.DualBridgeVpnService
import com.example.proxy.LogLevel
import com.example.proxy.NetworkDiagnostics
import com.example.proxy.ProxyProbeResult
import com.example.proxy.XrayCoreEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab {
    BRIDGE,
    CONFIGS,
    EXPRESS,
    SETTINGS
}

data class MainUiState(
    val selectedTab: AppTab = AppTab.BRIDGE,
    val profiles: List<TunnelProfile> = emptyList(),
    val settings: BridgeSettings = BridgeSettings(),
    val selectedProfile: TunnelProfile? = null,
    val runtime: BridgeRuntimeState = BridgeRuntimeState(),
    val companion: CompanionVpnStatus = CompanionVpnStatus(),
    val probe: ProxyProbeResult = ProxyProbeResult(),
    val pingingIds: Set<Long> = emptySet(),
    val isPingingAll: Boolean = false,
    val isXrayCoreAvailable: Boolean = false,
    val userMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val context = application.applicationContext
    private val repository = TunnelRepository(TunnelDatabase.getInstance(context).tunnelDao())
    private val preferences = AppPreferences(context)
    private val xrayAvailable = XrayCoreEngine.isAvailable

    private val _selectedTab = MutableStateFlow(AppTab.BRIDGE)
    private val _probe = MutableStateFlow(ProxyProbeResult())
    private val _pingingIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _isPingingAll = MutableStateFlow(false)
    private val _userMessage = MutableStateFlow<String?>(null)
    private val _companion = MutableStateFlow(
        CompanionVpnStatus(
            isExpressInstalled = NetworkDiagnostics.isPackageInstalled(
                context,
                NetworkDiagnostics.EXPRESS_VPN_PACKAGE
            ),
            isOpenVpnInstalled = NetworkDiagnostics.isPackageInstalled(
                context,
                NetworkDiagnostics.OPENVPN_CONNECT_PACKAGE
            ),
            isAnyVpnActive = NetworkDiagnostics.isAnyVpnActive(context),
            localLanIpv4 = NetworkDiagnostics.getLocalLanIpv4()
        )
    )

    val uiState: StateFlow<MainUiState> = combine(
        _selectedTab,
        repository.profiles,
        preferences.settings,
        BridgeStateHolder.state,
        combine(_companion, _probe, _pingingIds, _isPingingAll, _userMessage) { c, p, ids, all, msg ->
            AuxState(c, p, ids, all, msg)
        }
    ) { tab, profiles, settings, runtime, aux ->
        val selected = profiles.firstOrNull { it.id == settings.selectedProfileId }
            ?: profiles.firstOrNull()
        MainUiState(
            selectedTab = tab,
            profiles = profiles,
            settings = settings,
            selectedProfile = selected,
            runtime = runtime,
            companion = aux.companion,
            probe = aux.probe,
            pingingIds = aux.pingingIds,
            isPingingAll = aux.isPingingAll,
            isXrayCoreAvailable = xrayAvailable,
            userMessage = aux.userMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(isXrayCoreAvailable = xrayAvailable)
    )

    private data class AuxState(
        val companion: CompanionVpnStatus,
        val probe: ProxyProbeResult,
        val pingingIds: Set<Long>,
        val isPingingAll: Boolean,
        val userMessage: String?
    )

    init {
        viewModelScope.launch {
            NetworkDiagnostics.observeVpnActive(context).collect { active ->
                val prev = _companion.value.isAnyVpnActive
                _companion.update {
                    it.copy(
                        isAnyVpnActive = active,
                        localLanIpv4 = NetworkDiagnostics.getLocalLanIpv4()
                    )
                }
                if (active != prev) {
                    if (active) {
                        BridgeStateHolder.log(
                            LogLevel.SUCCESS,
                            "تونل VPN دوم (مثل ExpressVPN) روی سیستم شناسایی شد."
                        )
                    } else {
                        BridgeStateHolder.log(LogLevel.INFO, "اتصال VPN دوم قطع شد.")
                    }
                }
            }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
        if (tab == AppTab.EXPRESS || tab == AppTab.BRIDGE) {
            refreshCompanionStatus()
        }
    }

    fun refreshCompanionStatus() {
        _companion.update {
            it.copy(
                isExpressInstalled = NetworkDiagnostics.isPackageInstalled(
                    context,
                    NetworkDiagnostics.EXPRESS_VPN_PACKAGE
                ),
                isOpenVpnInstalled = NetworkDiagnostics.isPackageInstalled(
                    context,
                    NetworkDiagnostics.OPENVPN_CONNECT_PACKAGE
                ),
                isAnyVpnActive = NetworkDiagnostics.isAnyVpnActive(context),
                localLanIpv4 = NetworkDiagnostics.getLocalLanIpv4()
            )
        }
    }

    fun selectProfile(id: Long) {
        viewModelScope.launch {
            preferences.setSelectedProfileId(id)
            if (BridgeStateHolder.state.value.status == BridgeStatus.ERROR) {
                BridgeStateHolder.setDisconnected()
            }
        }
    }

    fun toggleBridge() {
        val current = uiState.value
        val status = current.runtime.status
        if (status == BridgeStatus.RUNNING || status == BridgeStatus.STARTING) {
            if (current.runtime.isVpnMode) {
                DualBridgeVpnService.stop(context)
            } else {
                DualBridgeService.stop(context)
            }
            _probe.value = ProxyProbeResult()
        } else {
            val profile = current.selectedProfile
            if (profile == null) {
                _userMessage.value = "ابتدا از تب کانفیگ‌ها یک لینک ss:// یا vless:// اضافه کنید."
                _selectedTab.value = AppTab.CONFIGS
                return
            }
            if (!xrayAvailable && profile.supportLevel == EngineSupportLevel.EXPORT_REQUIRED) {
                val msg = "این کانفیگ (${profile.transportSummary}) نیازمند هسته Xray است که در این نسخه نصب نشده. نسخه جدید با هسته Xray را از گیتهاب بیلد کنید."
                BridgeStateHolder.setError(msg)
                _userMessage.value = msg
                return
            }
            if (current.settings.useVpnMode) {
                if (!xrayAvailable) {
                    val msg = "حالت VPN کل سیستم نیازمند هسته Xray است. از حالت «پروکسی محلی» استفاده کنید یا نسخه Xray را از گیتهاب بیلد کنید."
                    BridgeStateHolder.setError(msg)
                    _userMessage.value = msg
                    return
                }
                startVpnServiceNow()
            } else {
                runCatching {
                    DualBridgeService.start(
                        context = context,
                        profileId = profile.id,
                        socksPort = current.settings.socksPort,
                        httpPort = current.settings.httpPort,
                        allowLan = current.settings.allowLan
                    )
                }.onFailure { err ->
                    val msg = "خطا در اجرای سرویس: ${err.message ?: "نامشخص"}"
                    BridgeStateHolder.setError(msg)
                    _userMessage.value = msg
                }
            }
        }
    }

    fun startVpnServiceNow() {
        val current = uiState.value
        val profile = current.selectedProfile ?: return
        runCatching {
            DualBridgeVpnService.start(
                context = context,
                profileId = profile.id,
                socksPort = current.settings.socksPort,
                httpPort = current.settings.httpPort,
                allowLan = current.settings.allowLan
            )
        }.onFailure { err ->
            val msg = "خطا در شروع سرویس VPN: ${err.message ?: "نامشخص"}"
            BridgeStateHolder.setError(msg)
            _userMessage.value = msg
        }
    }

    fun importFromText(rawText: String): String? {
        val multi = ConfigParser.parseMultiple(rawText)
        if (multi.isNotEmpty()) {
            viewModelScope.launch {
                val firstId = if (multi.size == 1) {
                    repository.save(multi.first())
                } else {
                    repository.saveAll(multi)
                    null
                }
                if (firstId != null && uiState.value.selectedProfile == null) {
                    preferences.setSelectedProfileId(firstId)
                }
                _userMessage.value = if (multi.size == 1) {
                    "کانفیگ «${multi.first().name}» با موفقیت ذخیره شد."
                } else {
                    "${multi.size} کانفیگ با موفقیت اضافه شد."
                }
                BridgeStateHolder.log(LogLevel.INFO, "${multi.size} کانفیگ وارد شد.")
            }
            return null
        }
        return when (val res = ConfigParser.parseSingle(rawText)) {
            is ParseResult.Error -> res.messageFa
            is ParseResult.Success -> {
                viewModelScope.launch {
                    val id = repository.save(res.profile)
                    if (uiState.value.selectedProfile == null) {
                        preferences.setSelectedProfileId(id)
                    }
                    _userMessage.value = "کانفیگ «${res.profile.name}» ذخیره شد."
                }
                null
            }
        }
    }

    fun saveManualProfile(profile: TunnelProfile) {
        viewModelScope.launch {
            val uri = ConfigParser.buildRawUri(profile)
            val savedId = repository.save(profile.copy(rawUri = uri))
            if (uiState.value.selectedProfile == null) {
                preferences.setSelectedProfileId(savedId)
            }
            _userMessage.value = "کانفیگ «${profile.name}» ذخیره شد."
        }
    }

    fun deleteProfile(id: Long) {
        viewModelScope.launch {
            repository.delete(id)
            if (uiState.value.settings.selectedProfileId == id) {
                preferences.setSelectedProfileId(null)
            }
            _userMessage.value = "کانفیگ حذف شد."
        }
    }

    fun pingProfile(profile: TunnelProfile) {
        viewModelScope.launch {
            _pingingIds.update { it + profile.id }
            val ms = NetworkDiagnostics.measureTcpPing(profile.host, profile.port)
            repository.updatePing(profile.id, ms)
            _pingingIds.update { it - profile.id }
            if (ms != null) {
                BridgeStateHolder.log(LogLevel.INFO, "پینگ ${profile.name}: ${ms}ms")
            } else {
                BridgeStateHolder.log(LogLevel.WARN, "پینگ ${profile.name}: عدم پاسخ")
            }
        }
    }

    fun pingAllProfiles() {
        val list = uiState.value.profiles
        if (list.isEmpty() || _isPingingAll.value) return
        viewModelScope.launch {
            _isPingingAll.value = true
            list.forEach { profile ->
                _pingingIds.update { it + profile.id }
                val ms = NetworkDiagnostics.measureTcpPing(profile.host, profile.port)
                repository.updatePing(profile.id, ms)
                _pingingIds.update { it - profile.id }
            }
            _isPingingAll.value = false
            _userMessage.value = "تست پینگ همه کانفیگ‌ها انجام شد."
        }
    }

    fun runProxyProbe() {
        val state = uiState.value
        if (state.runtime.status != BridgeStatus.RUNNING) {
            _userMessage.value = "ابتدا پل ارتباطی را روشن کنید."
            return
        }
        viewModelScope.launch {
            _probe.value = ProxyProbeResult(isTesting = true)
            _probe.value = NetworkDiagnostics.probeThroughLocalProxy(state.settings.socksPort)
        }
    }

    fun updatePorts(socksPort: Int, httpPort: Int) {
        viewModelScope.launch {
            preferences.setPorts(socksPort, httpPort)
            _userMessage.value = "پورت‌ها ذخیره شدند (SOCKS5: $socksPort | HTTP: $httpPort)."
        }
    }

    fun setAllowLan(allow: Boolean) {
        viewModelScope.launch {
            preferences.setAllowLan(allow)
            refreshCompanionStatus()
            val modeMsg = if (allow) "اشتراک‌گذاری هات‌اسپات (0.0.0.0) فعال شد." else "حالت فقط محلی (127.0.0.1) فعال شد."
            _userMessage.value = if (uiState.value.runtime.status == BridgeStatus.RUNNING) {
                "$modeMsg برای اعمال، پل را یک‌بار قطع و وصل کنید."
            } else {
                modeMsg
            }
        }
    }

    fun setUseVpnMode(enabled: Boolean) {
        viewModelScope.launch {
            val current = uiState.value
            if (current.runtime.status == BridgeStatus.RUNNING || current.runtime.status == BridgeStatus.STARTING) {
                if (current.runtime.isVpnMode) DualBridgeVpnService.stop(context)
                else DualBridgeService.stop(context)
                _probe.value = ProxyProbeResult()
            }
            preferences.setUseVpnMode(enabled)
            _userMessage.value = if (enabled) {
                "حالت VPN کل سیستم انتخاب شد (تمام ترافیک گوشی از تانل می‌گذرد)."
            } else {
                "حالت پروکسی محلی انتخاب شد (بدون اشغال اسلات VPN)."
            }
        }
    }

    fun launchExpressVpn() {
        val launched = NetworkDiagnostics.launchApp(context, NetworkDiagnostics.EXPRESS_VPN_PACKAGE)
        if (!launched) {
            _userMessage.value = "نرم‌افزار ExpressVPN روی این دستگاه نصب نیست."
        }
    }

    fun launchOpenVpn() {
        val launched = NetworkDiagnostics.launchApp(context, NetworkDiagnostics.OPENVPN_CONNECT_PACKAGE)
        if (!launched) {
            _userMessage.value = "اپلیکیشن OpenVPN Connect نصب نیست."
        }
    }

    fun clearLogs() {
        BridgeStateHolder.clearLogs()
    }

    fun notifyMessage(message: String) {
        _userMessage.value = message
    }

    fun consumeMessage() {
        _userMessage.value = null
    }
}
