package id.polinema.lms.feature.auth

import id.polinema.lms.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import id.polinema.lms.core.ui.components.warmShadow
import id.polinema.lms.core.ui.components.CardShape
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalAutofillManager
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.input.clearText
import id.polinema.lms.core.security.SiakadCredentials
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import id.polinema.lms.core.ui.theme.PolinemaTheme

@Composable
fun LoginScreen(
    viewModel: LoginViewModel,
    onLoginSuccess: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    val colors = PolinemaTheme.colors
    var passwordVisible by remember { mutableStateOf(false) }
    val nimState = rememberTextFieldState(state.nim)
    // Sengaja bukan rememberSaveable: password tidak boleh masuk saved instance state.
    val passwordState = remember { TextFieldState(state.password) }
    LaunchedEffect(nimState) { snapshotFlow { nimState.text.toString() }.collect(viewModel::updateNim) }
    LaunchedEffect(passwordState) { snapshotFlow { passwordState.text.toString() }.collect(viewModel::updatePassword) }

    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        onLoginSuccess()
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSaveDialog by remember { mutableStateOf(false) }
    // Autofill hanya untuk MENGISI (saran akun tersimpan di NIM & password). Penyimpanan lewat
    // Credential Manager, jadi sesi autofill dibatalkan agar tidak muncul pop up simpan kedua.
    val autofillManager = LocalAutofillManager.current
    val finishLogin: () -> Unit = {
        passwordState.clearText()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            onLoginSuccess()
        }
    }
    LaunchedEffect(state.loginSuccess) {
        if (state.loginSuccess) {
            autofillManager?.cancel()
            if (viewModel.shouldOfferCredentialSave(nimState.text.toString())) showSaveDialog = true else finishLogin()
        }
    }
    if (showSaveDialog) {
        // Dialog sendiri dulu (teks lembar Google tidak bisa diubah), baru lembar Credential Manager.
        // Aplikasi tidak menyimpan password; Google Password Manager yang menyimpannya.
        SavePasswordDialog(
            onContinue = {
                showSaveDialog = false
                scope.launch {
                    val nim = nimState.text.toString().trim()
                    if (SiakadCredentials.offerToSave(context, nim, passwordState.text.toString())) {
                        viewModel.markCredentialSaved(nim)
                    }
                    finishLogin()
                }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.ground)
            .safeDrawingPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .warmShadow(RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(colors.primaryBlue),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(108.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Tugas kuliah, tanpa kelewatan.",
            style = MaterialTheme.typography.headlineLarge,
            color = colors.textPrimary,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Masuk sekali dengan akun SiAkad. Tugas, materi, nilai, dan pengingat deadline langsung ada di HP-mu.",
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textSecondary,
        )

        Spacer(Modifier.height(28.dp))

        Surface(
            shape = CardShape,
            color = colors.surfaceCard,
            modifier = Modifier.warmShadow(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                // Field berbasis TextFieldState (syarat autofill Compose). NIM/password diisi dari password manager;
                // simpan password lewat Credential Manager setelah login.
                OutlinedTextField(
                    state = nimState,
                    label = { Text("NIM Mahasiswa") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    enabled = !state.isLoading,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                    modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Username },
                )

                Spacer(Modifier.height(14.dp))

                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text("Password SiAkad") },
                    enabled = !state.isLoading,
                    textObfuscationMode = if (passwordVisible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (passwordVisible) "Sembunyikan password" else "Tampilkan password",
                            )
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Done,
                    ),
                    onKeyboardAction = { viewModel.submitLogin() },
                    modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.Password },
                )

                if (state.errorMessage != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = colors.dangerBg,
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.dangerFg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))

                Button(
                    onClick = viewModel::submitLogin,
                    enabled = !state.isLoading,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primaryBlue,
                        contentColor = colors.onPrimaryBlue,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp),
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = colors.onPrimaryBlue,
                        )
                    } else {
                        Text("Masuk dengan SiAkad", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceSubtle,
        ) {
            Row(modifier = Modifier.padding(14.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Password hanya dipakai sekali untuk memverifikasi SiAkad dan tidak pernah disimpan. Sesi SPADA/Moodle diperbarui otomatis di perangkat Anda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                )
            }
        }
    }
}
