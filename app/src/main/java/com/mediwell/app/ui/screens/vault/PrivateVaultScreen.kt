package com.mediwell.app.ui.screens.vault

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.mediwell.app.data.repository.PrivateVaultRepository
import kotlinx.coroutines.launch

@Composable
fun PrivateVaultScreen(
    userId: String,
    vaultRepository: PrivateVaultRepository,
    onUnlocked: () -> Unit
) {
    var remoteVaultExists by remember(userId) { mutableStateOf<Boolean?>(null) }
    var passphrase by remember(userId) { mutableStateOf("") }
    var confirmation by remember(userId) { mutableStateOf("") }
    var busy by remember(userId) { mutableStateOf(false) }
    var error by remember(userId) { mutableStateOf<String?>(null) }
    var retryCount by remember(userId) { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(userId, retryCount) {
        error = null
        runCatching { vaultRepository.hasRemoteVault(userId) }
            .onSuccess { remoteVaultExists = it }
            .onFailure {
                remoteVaultExists = null
                error = "Couldn't reach secure storage. Check your connection and retry."
            }
    }

    val isCreating = remoteVaultExists == false
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(
                if (isCreating) "Create your private vault" else "Unlock your private vault",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (isCreating) "Your saved health information will be encrypted on this device before it is written to your private vault. Choose a separate passphrase with at least 12 characters."
                else "Enter your vault passphrase to decrypt your health information on this device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Text(
                "Your passphrase is never sent to Supabase. If you forget it and no device remains unlocked, the encrypted data cannot be recovered.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = passphrase,
                onValueChange = { passphrase = it; error = null },
                label = { Text("Vault passphrase") },
                modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true
            )
            if (isCreating) {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = confirmation,
                    onValueChange = { confirmation = it; error = null },
                    label = { Text("Confirm passphrase") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true
                )
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        error = null
                        runCatching {
                            if (isCreating && passphrase != confirmation) throw IllegalArgumentException("Passphrases do not match.")
                            vaultRepository.unlockOrCreate(userId, passphrase)
                        }.onSuccess {
                            passphrase = ""
                            confirmation = ""
                            onUnlocked()
                        }.onFailure {
                            error = it.message ?: "Could not unlock the private vault."
                        }
                        busy = false
                    }
                },
                enabled = remoteVaultExists != null && !busy && passphrase.length >= 12 && (!isCreating || confirmation.length >= 12),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (busy || remoteVaultExists == null) CircularProgressIndicator()
                else Text(if (isCreating) "Create vault" else "Unlock vault")
            }
            if (remoteVaultExists == null && error != null) {
                TextButton(onClick = { retryCount++ }, modifier = Modifier.fillMaxWidth()) {
                    Text("Retry connection")
                }
            }
        }
    }
}
