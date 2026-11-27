package com.example.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.model.QuoteCatalog
import java.util.Calendar

object QuoteNotificationManager {
    private const val CHANNEL_QUOTES = "micmint_daily_quotes"
    private const val CHANNEL_BUDGETS = "micmint_budget_guardrails"
    private const val QUOTE_NOTIF_ID = 1001
    private const val QUOTE_ALARM_REQ_CODE = 2001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val quoteChannel = NotificationChannel(
                CHANNEL_QUOTES,
                context.getString(R.string.notification_channel_quotes_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.notification_channel_quotes_desc)
            }
            val budgetChannel = NotificationChannel(
                CHANNEL_BUDGETS,
                context.getString(R.string.notification_channel_budgets_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notification_channel_budgets_desc)
            }
            nm.createNotificationChannel(quoteChannel)
            nm.createNotificationChannel(budgetChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun scheduleDailyQuote(context: Context, enabled: Boolean, hourOfDay: Int = 9, minute: Int = 0) {
        ensureChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, DailyQuoteReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            QUOTE_ALARM_REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (!enabled) {
            alarmManager.cancel(pendingIntent)
            return
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hourOfDay)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pendingIntent
        )
    }

    fun showDailyQuoteNotification(context: Context): Boolean {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return false

        val quote = QuoteCatalog.quoteForToday()
        val openQuoteIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("micmint://quote")
            putExtra("open_quote", true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val readPendingIntent = PendingIntent.getActivity(
            context,
            101,
            openQuoteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_QUOTES)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(context.getString(R.string.quote_of_the_day))
            .setContentText("\"${quote.quote}\" — ${quote.author}")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("\"${quote.quote}\"\n— ${quote.author}\n\nIQ Tip: ${quote.actionTip}")
            )
            .setContentIntent(readPendingIntent)
            .addAction(0, context.getString(R.string.read_quote), readPendingIntent)
            .setAutoCancel(true)
            .build()

        return try {
            NotificationManagerCompat.from(context).notify(QUOTE_NOTIF_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun showBudgetGuardrailNotification(
        context: Context,
        category: String,
        percent: Int,
        daysLeft: Int
    ) {
        ensureChannels(context)
        if (!hasNotificationPermission(context)) return

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            102 + category.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = "$category is $percent% used with $daysLeft days left this month."
        val notification = NotificationCompat.Builder(context, CHANNEL_BUDGETS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("MicMint Budget Guardrail")
            .setContentText(body)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(3000 + (category.hashCode() and 0xFF), notification)
        } catch (_: SecurityException) {
        }
    }
}
