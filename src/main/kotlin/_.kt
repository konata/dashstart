@file:JvmName("_")

import android.content.IIntentReceiver
import android.content.IIntentSender
import android.content.Intent
import android.content.IntentSender
import android.content.pm.IPackageManager
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.EXTRA_STATUS
import android.content.pm.PackageInstaller.EXTRA_STATUS_MESSAGE
import android.content.pm.PackageInstaller.STATUS_PENDING_USER_ACTION
import android.content.pm.PackageInstaller.STATUS_SUCCESS
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.ServiceManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.withTimeout
import java.io.File
import kotlin.system.exitProcess

suspend fun main(args: Array<String>) {
  runCatching { install(args.single()) }.onFailure {
    it.printStackTrace(System.err)
    exitProcess(1)
  }
}


suspend fun install(path: String) = coroutineScope {
  val apk = File(path)
  require(apk.isFile) { "missing apk: $path" }

  val installer = IPackageManager.Stub.asInterface(ServiceManager.getService("package")).packageInstaller
  val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
    setSize(apk.length())
    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    installFlags = installFlags or PackageManager.INSTALL_REPLACE_EXISTING or PackageManager.INSTALL_ALLOW_TEST
  }

  val sessionId = installer.createSession(params, "com.android.shell", null, 0)
  val session = installer.openSession(sessionId)
  try {
    ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { session.write("base.apk", 0, apk.length(), it) }
    withTimeout(30_000L) {
      merge(callbackFlow {
        session.commit(IntentSender(object : IIntentSender.Stub() {
          override fun send(code: Int, intent: Intent, resolvedType: String?, whitelistToken: IBinder?, finishedReceiver: IIntentReceiver?, requiredPermission: String?, options: Bundle?) {
            val status = intent.getIntExtra(EXTRA_STATUS, -1)
            val message = intent.getStringExtra(EXTRA_STATUS_MESSAGE) ?: ""
            trySend(status to message)
          }
        } as IIntentSender), false)
        awaitClose { }
      }, sequence<PackageInstaller.SessionInfo> {
        while (true) yield(installer.getSessionInfo(sessionId))
      }.asFlow().onEach { delay(250L) }.filter { it.isCommitted && it.isSealed && !it.isPreApprovalRequested }.map { STATUS_PENDING_USER_ACTION to "active commit" }.take(1)).map { (code, message) ->
        println("code:$code, message:$message")
        when (code) {
          STATUS_PENDING_USER_ACTION -> {
            installer.setPermissionsResult(sessionId, true)
            false
          }

          STATUS_SUCCESS -> true
          else -> error("error-> code:$code message:$message")
        }
      }.filter { it }.onEach { delay(200L) }.first()
    }
  } finally {
    session.close()
  }
}
