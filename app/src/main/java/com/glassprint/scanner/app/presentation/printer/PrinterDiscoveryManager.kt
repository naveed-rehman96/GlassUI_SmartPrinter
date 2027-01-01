package com.glassprint.scanner.app.presentation.printer

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

class PrinterDiscoveryManager(context: Context) {

    private val nsdManager = context.getSystemService(NsdManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _printers = MutableLiveData<List<PrinterInfo>>(emptyList())
    val printers: LiveData<List<PrinterInfo>> = _printers

    private val _isScanning = MutableLiveData(false)
    val isScanning: LiveData<Boolean> = _isScanning

    private val _failed = MutableLiveData(false)
    /** True when the system refused to start discovery (e.g. Wi-Fi off). */
    val failed: LiveData<Boolean> = _failed

    private val lock = Any()
    private var isResolving = false
    private val resolveQueue = ArrayDeque<NsdServiceInfo>()
    private val resolvedHosts = mutableSetOf<String>()
    private var discoveryStarted = false

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            mainHandler.post { _isScanning.value = false; _failed.value = true }
            discoveryStarted = false
        }

        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

        override fun onDiscoveryStarted(serviceType: String) {
            mainHandler.post { _isScanning.value = true }
        }

        override fun onDiscoveryStopped(serviceType: String) {
            mainHandler.post { _isScanning.value = false }
        }

        override fun onServiceFound(service: NsdServiceInfo) {
            synchronized(lock) {
                resolveQueue.addLast(service)
                if (!isResolving) resolveNext()
            }
        }

        override fun onServiceLost(service: NsdServiceInfo) {}
    }

    private fun resolveNext() {
        // Must be called inside synchronized(lock)
        val next = resolveQueue.removeFirstOrNull() ?: run { isResolving = false; return }
        isResolving = true
        try {
            nsdManager.resolveService(next, object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                    synchronized(lock) { resolveNext() }
                }

                override fun onServiceResolved(info: NsdServiceInfo) {
                    val host = info.host?.hostAddress
                    if (host != null) {
                        synchronized(lock) {
                            if (resolvedHosts.add(host)) {
                                val printer = PrinterInfo(
                                    name = info.serviceName.replace("\\032", " "),
                                    host = host,
                                    port = if (info.port > 0) info.port else 631
                                )
                                val updated = (_printers.value ?: emptyList()) + printer
                                mainHandler.post { _printers.value = updated }
                            }
                        }
                    }
                    synchronized(lock) { resolveNext() }
                }
            })
        } catch (e: Exception) {
            synchronized(lock) { isResolving = false }
        }
    }

    fun startDiscovery() {
        if (discoveryStarted) return
        synchronized(lock) {
            resolveQueue.clear()
            resolvedHosts.clear()
            isResolving = false
        }
        _printers.postValue(emptyList())
        _failed.postValue(false)
        discoveryStarted = true
        try {
            nsdManager.discoverServices("_ipp._tcp", NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: Exception) {
            discoveryStarted = false
            _isScanning.postValue(false)
            _failed.postValue(true)
        }
    }

    fun stopDiscovery() {
        if (!discoveryStarted) return
        discoveryStarted = false
        try {
            nsdManager.stopServiceDiscovery(discoveryListener)
        } catch (e: Exception) {
            _isScanning.postValue(false)
        }
    }
}
