package io.github.fate_grand_automata.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.fate_grand_automata.R
import kotlinx.coroutines.delay
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/**
 * A compact server clock card showing current time and time-to-daily-reset for each FGO server.
 *
 * FGO daily reset times (all at local midnight):
 *  JP  — Asia/Tokyo   (UTC+9)
 *  NA  — America/Los_Angeles (UTC-8 / UTC-7 DST)
 *  TW/CN — Asia/Shanghai (UTC+8)
 *  KR  — Asia/Seoul   (UTC+9, same as JP)
 */
@Composable
fun ServerClockCard(modifier: Modifier = Modifier) {
    var now by remember { mutableStateOf(ZonedDateTime.now()) }

    LaunchedEffect(Unit) {
        while (true) {
            now = ZonedDateTime.now()
            delay(60_000L) // update every minute
        }
    }

    val servers = listOf(
        stringResource(R.string.server_clock_jp) to "Asia/Tokyo",
        stringResource(R.string.server_clock_na) to "America/Los_Angeles",
        stringResource(R.string.server_clock_tw) to "Asia/Shanghai",
        stringResource(R.string.server_clock_kr) to "Asia/Seoul",
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                stringResource(R.string.server_clock_title),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                servers.forEach { (label, zoneId) ->
                    ServerEntry(label = label, zoneId = zoneId, now = now)
                }
            }
        }
    }
}

@Composable
private fun ServerEntry(label: String, zoneId: String, now: ZonedDateTime) {
    val serverTime = now.withZoneSameInstant(ZoneId.of(zoneId))
    val timeStr = serverTime.format(DateTimeFormatter.ofPattern("HH:mm"))

    // Time until next midnight in this server's timezone
    val nextMidnight = serverTime.toLocalDate().plusDays(1).atStartOfDay(ZoneId.of(zoneId))
    val secondsUntilReset = java.time.Duration.between(serverTime, nextMidnight).seconds
    val hoursLeft = secondsUntilReset / 3600
    val minsLeft = (secondsUntilReset % 3600) / 60
    val resetStr = when {
        hoursLeft > 0 -> "${hoursLeft}h ${minsLeft}m"
        else -> "${minsLeft}m"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Bold,
        )
        Text(
            timeStr,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            stringResource(R.string.server_clock_resets_in, resetStr),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
