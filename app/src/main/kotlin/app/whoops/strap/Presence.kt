package app.whoops.strap

import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.content.Context
import android.content.IntentSender
import android.util.Log
import app.whoops.app
import java.util.Locale

/**
 * Keeps Whoops running with no notification (DESIGN §6). Android binds this service while a strap that the user
 * linked to Whoops is connected or near, and starts the process for that when necessary. The application object
 * starts to listen when the process starts.
 */
class Presence : CompanionDeviceService() {
    /** A linked strap connected to this phone, by any app: take it now, not at the next slow look (DESIGN §3). */
    @Suppress("OVERRIDE_DEPRECATION") // Android 16 has a new callback, but it still calls this one, as Android 15 does.
    override fun onDeviceAppeared(associationInfo: AssociationInfo) {
        if (app.prefs.state.value.on) app.session.retry()
    }

    companion object {
        private const val TAG = "Whoops"

        /** The error text of Android when the user pressed "Don't allow" (`REASON_USER_REJECTED`, a hidden constant). */
        private const val REFUSED = "user_rejected"

        /** A request is open. In the process, not in the UI: the answer can come after the screen that asked is gone. */
        private var asking = false

        /** The addresses of the straps that the user linked to Whoops, in the form of `BluetoothDevice.address`. */
        fun addresses(context: Context): Set<String> =
            links(context).mapNotNull { it.deviceMacAddress?.toString()?.uppercase(Locale.ROOT) }.toSet()

        /**
         * Asks the user to link the strap at [address] to Whoops, and then watches it. Android shows a dialog once for
         * each strap; [onDialog] gets it. [onFailure] tells if the user refused; if not, the dialog went away with no
         * answer. Does nothing while a request is open. Call it on the main thread.
         */
        fun link(context: Context, address: String, onDialog: (IntentSender) -> Unit, onFailure: (refused: Boolean) -> Unit) {
            if (asking) return
            asking = true
            val request = AssociationRequest.Builder()
                // With one address, Android finds the strap among the paired devices and does not scan.
                .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
                .setSingleDevice(true)
                .build()
            val callback = object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) {
                    // The screen that asked can be gone already.
                    runCatching { onDialog(intentSender) }.onFailure { asking = false }
                }

                override fun onAssociationCreated(associationInfo: AssociationInfo) {
                    asking = false
                    watch(context)
                }

                override fun onFailure(error: CharSequence?) {
                    asking = false
                    onFailure(error?.toString() == REFUSED)
                }
            }
            runCatching { context.getSystemService(CompanionDeviceManager::class.java).associate(request, context.mainExecutor, callback) }
                .onFailure {
                    Log.w(TAG, it.javaClass.name)
                    asking = false
                    onFailure(false)
                }
        }

        /**
         * Android keeps Whoops running while a linked strap is connected or near. This stays on also when the switch
         * is off: Android does not report a strap that connected before the watch began (DESIGN §6).
         */
        @Suppress("DEPRECATION") // The request API of Android 16 does the same. The address API also runs on Android 15.
        fun watch(context: Context) {
            val manager = context.getSystemService(CompanionDeviceManager::class.java)
            for (link in links(context)) {
                val address = link.deviceMacAddress?.toString() ?: continue
                runCatching { manager.startObservingDevicePresence(address) }
                    .onFailure { Log.w(TAG, it.javaClass.name) }
            }
        }

        private fun links(context: Context): List<AssociationInfo> =
            runCatching { context.getSystemService(CompanionDeviceManager::class.java).myAssociations }.getOrDefault(emptyList())
    }
}
