package com.vvasilev.f1race.presentation.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vvasilev.f1race.domain.model.DataSource
import com.vvasilev.f1race.domain.model.RaceStatus

@Composable
fun RaceControls(
    raceStatus: RaceStatus,
    dataSource: DataSource,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRefresh: () -> Unit,
    onDataSourceChange: (DataSource) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (raceStatus == RaceStatus.IN_PROGRESS) {
            Button(
                onClick = onStop,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error
                )
            ) {
                Text("STOP")
            }
        } else {
            Button(
                onClick = onStart,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text("START RACE")
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        OutlinedButton(onClick = onRefresh) {
            Text("RESET")
        }

        Spacer(modifier = Modifier.width(12.dp))

        FilterChip(
            selected = dataSource == DataSource.LIVE,
            onClick = { onDataSourceChange(DataSource.LIVE) },
            label = { Text("LIVE") }
        )

        Spacer(modifier = Modifier.width(6.dp))

        FilterChip(
            selected = dataSource == DataSource.SIMULATION,
            onClick = { onDataSourceChange(DataSource.SIMULATION) },
            label = { Text("SIM") }
        )
    }
}
