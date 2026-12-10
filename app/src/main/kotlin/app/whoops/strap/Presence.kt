package app.whoops.strap

import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.companion.CompanionDeviceService
import android.content.Context
import android.content.IntentSender
import android.util.Log

/**
 * Keeps Whoops running with no notification (DESIGN §6). Android binds this service while a strap that the user
 * linked to Whoops is connected or near, and starts the process for that when necessary. The service has no code:
 * the application object starts to listen when the process starts.
 */
class Presence : CompanionDeviceService() {
    companion object {
        private const val TAG = "Whoops"

        /** True when the user linked the strap at [address] to Whoops. */
        fun linked(context: Context, address: String): Boolean =
            links(context).any { it.deviceMacAddress?.toString().equals(address, ignoreCase = true) }

        /**
         * Asks the user to link the strap at [address] to Whoops. Android shows a dialog once for each strap;
         * [onDialog] gets it. [onResult] gets the answer.
         */
        fun link(context: Context, address: String, onDialog: (IntentSender) -> Unit, onResult: (Boolean) -> Unit) {
            val request = AssociationRequest.Builder()
                // With one address, Android finds the strap among the paired devices and does not scan.
                .addDeviceFilter(BluetoothDeviceFilter.Builder().setAddress(address).build())
                .setSingleDevice(true)
                .build()
            val callback = object : CompanionDeviceManager.Callback() {
                override fun onAssociationPending(intentSender: IntentSender) = onDialog(intentSender)

                override fun onAssociationCreated(associationInfo: AssociationInfo) = onResult(true)

                override fun onFailure(error: CharSequence?) = onResult(false)
            }
            runCatching { context.getSystemService(CompanionDeviceManager::class.java).associate(request, context.mainExecutor, callback) }
                .onFailure {
                    Log.w(TAG, it.javaClass.name)
                    onResult(false)
                }
        }

        /** With [on], Android keeps Whoops running while a linked strap is connected or near. */
        @Suppress("DEPRECATION") // The request API of Android 16 does the same. The address API also runs on Android 15.
        fun watch(context: Context, on: Boolean) {
            val manager = context.getSystemService(CompanionDeviceManager::class.java)
            for (link in links(context)) {
                val address = link.deviceMacAddress?.toString() ?: continue
                runCatching { if (on) manager.startObservingDevicePresence(address) else manager.stopObservingDevicePresence(address) }
                    .onFailure { Log.w(TAG, it.javaClass.name) }
            }
        }

        private fun links(context: Context): List<AssociationInfo> =
            runCatching { context.getSystemService(CompanionDeviceManager::class.java).myAssociations }.getOrDefault(emptyList())
    }
}
