package com.baseline.app.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.baseline.app.ui.theme.BaselineTheme

class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            BaselineTheme {
                Scaffold { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Baseline & Health Connect",
                            style = MaterialTheme.typography.headlineSmall,
                        )
                        Text(
                            text = "Baseline is a local-first recovery and health synthesis dashboard with no developer accounts, ads, analytics SDKs, or developer servers.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = "Baseline requests read-only access to synthesize your daily recovery score, strain, sleep debt, body weight trend, and blood pressure zones locally on your device:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text("• Heart Rate Variability (RMSSD) & Resting Heart Rate", style = MaterialTheme.typography.bodySmall)
                        Text("• Sleep sessions, duration, bedtime & wake consistency", style = MaterialTheme.typography.bodySmall)
                        Text("• Steps, Active Calories Burned & Exercise Sessions", style = MaterialTheme.typography.bodySmall)
                        Text("• Weight, Body Fat %, and Lean Body Mass", style = MaterialTheme.typography.bodySmall)
                        Text("• Blood Pressure readings (AM/PM and AHA zones)", style = MaterialTheme.typography.bodySmall)
                        Text("• Blood Oxygen Saturation (SpO2) & Respiratory Rate", style = MaterialTheme.typography.bodySmall)
                        Text("• Nutrition (calories & alcohol records) for impact correlations", style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "Optional local Calendar workday sync stays strictly on-device. Your data only leaves your device if you explicitly export or share a report/backup, or enable optional Gemini AI insights with your own API key (sent directly to Google's Gemini API over HTTPS).",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { finish() },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Close")
                        }
                    }
                }
            }
        }
    }
}
