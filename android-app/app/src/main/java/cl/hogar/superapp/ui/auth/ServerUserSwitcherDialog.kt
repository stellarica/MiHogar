package cl.hogar.superapp.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import cl.hogar.superapp.data.ocr_and_sync.ServerAuthClient
import cl.hogar.superapp.data.ocr_and_sync.ServerPublicUser
import kotlinx.coroutines.launch

/**
 * Diálogo interactivo para reemplazar el cambio hardcoded de usuarios en MainActivityAndScreens.kt:
 * 1) Al abrirse, consulta `GET /api/v1/auth/users` en tu servidor real.
 * 2) Al seleccionar un usuario, consulta `POST /api/v1/auth/login`:
 *    - Si el servidor devuelve `MUST_SET_PIN` (o `user.mustSetPin == true`), pide crear
 *      un PIN de 4 dígitos y llama a `POST /api/v1/auth/set-pin`.
 *    - Si ya tiene PIN, pide ingresarlo y valida contra `POST /api/v1/auth/login`.
 * 3) Al autenticarse, entrega `userId`, `username`, `displayName` y `apiToken` a la app
 *    y refresca los hogares permitidos para ese usuario.
 */
@Composable
fun ServerUserSwitcherDialog(
    serverBaseUrl: String,
    authClient: ServerAuthClient,
    onDismiss: () -> Unit,
    onAuthenticated: (userId: String, username: String, displayName: String, apiToken: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var serverUsers by remember { mutableStateOf<List<ServerPublicUser>>(emptyList()) }
    var selectedUser by remember { mutableStateOf<ServerPublicUser?>(null) }
    var pinInput by remember { mutableStateOf("") }
    var isSettingFirstPin by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf("Cargando usuarios desde $serverBaseUrl...") }
    var isBusy by remember { mutableStateOf(false) }

    LaunchedEffect(serverBaseUrl) {
        isBusy = true
        val res = authClient.fetchServerUsers(serverBaseUrl)
        isBusy = false
        res.onSuccess { list ->
            serverUsers = list
            statusMessage = if (list.isEmpty()) {
                "No hay usuarios registrados en el servidor."
            } else {
                "Selecciona un usuario registrado en el servidor:"
            }
        }.onFailure { err ->
            statusMessage = err.message ?: "Error al consultar usuarios del servidor."
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when {
                    selectedUser == null -> "Cambiar Usuario (Servidor)"
                    isSettingFirstPin -> "Primer Inicio: Crear PIN (4 dígitos)"
                    else -> "Ingresar PIN de 4 Dígitos"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(statusMessage, style = MaterialTheme.typography.bodySmall)

                if (selectedUser == null) {
                    serverUsers.forEach { user ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    selectedUser = user
                                    pinInput = ""
                                    // Verificar con el servidor si requiere establecer PIN por primera vez
                                    if (user.mustSetPin) {
                                        isSettingFirstPin = true
                                        statusMessage = "Es la primera vez que ingresa ${user.displayName} (@${user.username}). Crea un PIN de 4 dígitos:"
                                    } else {
                                        isSettingFirstPin = false
                                        statusMessage = "Ingresa el PIN de 4 dígitos de ${user.displayName} (@${user.username}):"
                                    }
                                },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = "${user.displayName} (@${user.username})",
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (user.mustSetPin) "Sin PIN aún — Se pedirá crear PIN de 4 dígitos" else "PIN configurado",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (user.mustSetPin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value ->
                            pinInput = value.filter { it.isDigit() }.take(4)
                        },
                        label = {
                            Text(if (isSettingFirstPin) "Nuevo PIN (4 dígitos)" else "PIN de 4 dígitos")
                        },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                selectedUser = null
                                pinInput = ""
                                statusMessage = "Selecciona un usuario registrado en el servidor:"
                            }
                        ) {
                            Text("Volver")
                        }

                        Button(
                            enabled = !isBusy && pinInput.length == 4,
                            onClick = {
                                val user = selectedUser ?: return@Button
                                isBusy = true
                                scope.launch {
                                    val result = if (isSettingFirstPin) {
                                        authClient.setFirstTimePin(serverBaseUrl, user.username, pinInput)
                                    } else {
                                        authClient.login(serverBaseUrl, user.username, pinInput)
                                    }
                                    isBusy = false
                                    result.onSuccess { authResp ->
                                        when (authResp.status) {
                                            "MUST_SET_PIN" -> {
                                                isSettingFirstPin = true
                                                pinInput = ""
                                                statusMessage = authResp.message
                                            }
                                            "OK" -> {
                                                val uid = authResp.userId ?: user.userId
                                                val token = authResp.apiToken ?: ""
                                                authClient.refreshAllowedHomes(serverBaseUrl, uid, token)
                                                onAuthenticated(
                                                    uid,
                                                    authResp.username ?: user.username,
                                                    authResp.displayName ?: user.displayName,
                                                    token
                                                )
                                                onDismiss()
                                            }
                                            else -> {
                                                statusMessage = authResp.message.ifBlank { "PIN incorrecto." }
                                                pinInput = ""
                                            }
                                        }
                                    }.onFailure { err ->
                                        statusMessage = err.message ?: "Error al autenticar."
                                    }
                                }
                            }
                        ) {
                            Text(if (isSettingFirstPin) "Guardar PIN e Ingresar" else "Ingresar")
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar")
            }
        }
    )
}