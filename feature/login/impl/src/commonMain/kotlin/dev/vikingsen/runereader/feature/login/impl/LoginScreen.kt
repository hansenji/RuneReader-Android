package dev.vikingsen.runereader.feature.login.impl

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.drop
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Label
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import dev.vikingsen.runereader.feature.login.impl.resources.*
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.vikingsen.runereader.core.model.ServerType

@Composable
fun LoginRouteScreen(
    viewModel: LoginViewModel,
    onLoginSuccess: (isReauth: Boolean) -> Unit,
    onLocalOnly: () -> Unit,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val latestOnLoginSuccess by rememberUpdatedState(onLoginSuccess)
    val latestOnLocalOnly by rememberUpdatedState(onLocalOnly)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LoginEvent.LoginSuccess -> latestOnLoginSuccess(event.shouldPop)
                LoginEvent.LocalOnlySelected -> latestOnLocalOnly()
            }
        }
    }

    LoginScreen(
        uiState = uiState,
        onServerTypeSelected = viewModel::onServerTypeSelected,
        onKosyncEnabledChanged = viewModel::onKosyncEnabledChanged,
        onServerNameChanged = viewModel::onServerNameChanged,
        onServerUrlChanged = viewModel::onServerUrlChanged,
        onUsernameChanged = viewModel::onUsernameChanged,
        onPasswordChanged = viewModel::onPasswordChanged,
        onTogglePasswordVisibility = viewModel::togglePasswordVisibility,
        onSubmitLogin = viewModel::submitLogin,
        onUseLocalOnly = viewModel::enterLocalOnlyMode,
        onNavigateBack = onNavigateBack,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    uiState: LoginUiState,
    onServerTypeSelected: (ServerType) -> Unit = {},
    onKosyncEnabledChanged: (Boolean) -> Unit = {},
    onServerNameChanged: (String) -> Unit = {},
    onServerUrlChanged: (String) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onPasswordChanged: (String) -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onSubmitLogin: () -> Unit,
    onUseLocalOnly: () -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            if (uiState.isReauth || uiState.isAddingServer) {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            enabled = !uiState.isLoading,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(Res.string.login_cd_navigate_back),
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        navigationIconContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LoginHeader(
                    isReauth = uiState.isReauth,
                    isAddingServer = uiState.isAddingServer,
                    serverType = uiState.serverType,
                )

                Spacer(modifier = Modifier.height(28.dp))

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (!uiState.isReauth) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = stringResource(Res.string.login_server_type_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    ServerType.entries.forEach { option ->
                                        val label = when (option) {
                                            ServerType.KAVITA -> stringResource(Res.string.login_server_type_kavita)
                                            ServerType.CALIBRE_WEB -> stringResource(Res.string.login_server_type_cwa)
                                            ServerType.GENERIC_OPDS -> stringResource(Res.string.login_server_type_generic)
                                        }
                                        FilterChip(
                                            selected = uiState.serverType == option,
                                            onClick = { onServerTypeSelected(option) },
                                            enabled = !uiState.isLoading,
                                            label = { Text(label) },
                                        )
                                    }
                                }
                            }
                        }
                        val fieldColors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                            errorBorderColor = MaterialTheme.colorScheme.error,
                            focusedLabelColor = MaterialTheme.colorScheme.primary,
                            unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            cursorColor = MaterialTheme.colorScheme.primary,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        )

                        OutlinedTextField(
                            value = uiState.serverName,
                            onValueChange = onServerNameChanged,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !uiState.isLoading,
                            singleLine = true,
                            label = { Text(text = stringResource(Res.string.login_server_name_label)) },
                            placeholder = {
                                Text(
                                    text = stringResource(Res.string.login_server_name_placeholder),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Label,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                        )

                        OutlinedTextField(
                            value = uiState.serverUrl,
                            onValueChange = onServerUrlChanged,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !uiState.isLoading,
                            singleLine = true,
                            label = {
                                Text(
                                    text = if (uiState.serverType == ServerType.KAVITA) {
                                        stringResource(Res.string.login_server_url_label)
                                    } else {
                                        stringResource(Res.string.login_catalog_url_label)
                                    },
                                )
                            },
                            placeholder = {
                                Text(
                                    text = when (uiState.serverType) {
                                        ServerType.KAVITA -> stringResource(Res.string.login_server_url_placeholder)
                                        ServerType.CALIBRE_WEB -> "https://cwa.example.com/opds"
                                        ServerType.GENERIC_OPDS -> "https://example.com/opds"
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = stringResource(Res.string.login_cd_server_icon),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            isError = uiState.serverUrlErrorRes != null,
                            supportingText = {
                                val errorRes = uiState.serverUrlErrorRes
                                val previewUrl = uiState.normalizedServerUrl
                                when {
                                    errorRes != null -> Text(
                                        text = stringResource(errorRes),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    previewUrl != null -> Text(
                                        text = stringResource(Res.string.login_server_url_normalized_hint, previewUrl),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                        )

                        OutlinedTextField(
                            value = uiState.username,
                            onValueChange = onUsernameChanged,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !uiState.isLoading,
                            singleLine = true,
                            label = {
                                Text(
                                    text = if (uiState.serverType == ServerType.KAVITA) {
                                        stringResource(Res.string.login_username_label)
                                    } else {
                                        stringResource(Res.string.login_username_optional_label)
                                    },
                                )
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(Res.string.login_username_placeholder),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = stringResource(Res.string.login_cd_username_icon),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            isError = uiState.usernameErrorRes != null,
                            supportingText = uiState.usernameErrorRes?.let { errorRes ->
                                {
                                    Text(
                                        text = stringResource(errorRes),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) },
                            ),
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                        )

                        val passwordState = rememberReportingTextFieldState(uiState.password, onPasswordChanged)
                        OutlinedSecureTextField(
                            state = passwordState,
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !uiState.isLoading,
                            label = {
                                Text(
                                    text = if (uiState.serverType == ServerType.KAVITA) {
                                        stringResource(Res.string.login_password_label)
                                    } else {
                                        stringResource(Res.string.login_password_optional_label)
                                    },
                                )
                            },
                            placeholder = {
                                Text(
                                    text = stringResource(Res.string.login_password_placeholder),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = stringResource(Res.string.login_cd_password_icon),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = onTogglePasswordVisibility,
                                    enabled = !uiState.isLoading,
                                ) {
                                    Icon(
                                        imageVector = if (uiState.isPasswordVisible) {
                                            Icons.Rounded.VisibilityOff
                                        } else {
                                            Icons.Rounded.Visibility
                                        },
                                        contentDescription = stringResource(
                                            if (uiState.isPasswordVisible) {
                                                Res.string.login_cd_hide_password
                                            } else {
                                                Res.string.login_cd_show_password
                                            },
                                        ),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            },
                            textObfuscationMode = if (uiState.isPasswordVisible) {
                                TextObfuscationMode.Visible
                            } else {
                                TextObfuscationMode.Hidden
                            },
                            isError = uiState.passwordErrorRes != null,
                            supportingText = uiState.passwordErrorRes?.let { errorRes ->
                                {
                                    Text(
                                        text = stringResource(errorRes),
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done,
                                autoCorrectEnabled = false,
                            ),
                            onKeyboardAction = KeyboardActionHandler {
                                focusManager.clearFocus()
                                onSubmitLogin()
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = fieldColors,
                        )

                        if (uiState.serverType == ServerType.KAVITA || uiState.serverType == ServerType.CALIBRE_WEB) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.login_kosync_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = when (uiState.serverType) {
                                            ServerType.KAVITA ->
                                                stringResource(Res.string.login_kosync_kavita_subtitle)
                                            ServerType.CALIBRE_WEB ->
                                                stringResource(Res.string.login_kosync_cwa_subtitle)
                                            ServerType.GENERIC_OPDS -> ""
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = uiState.kosyncEnabled,
                                    onCheckedChange = onKosyncEnabledChanged,
                                    enabled = !uiState.isLoading,
                                )
                            }
                        }

                        val resolvedErrorText = uiState.generalErrorMessage
                            ?: uiState.generalErrorRes?.let { stringResource(it) }
                        AnimatedVisibility(visible = resolvedErrorText != null) {
                            resolvedErrorText?.let { errorText ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                                    border = BorderStroke(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = stringResource(Res.string.login_cd_error_icon),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = errorText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }

                        Button(
                            onClick = {
                                focusManager.clearFocus()
                                onSubmitLogin()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f),
                            ),
                        ) {
                            if (uiState.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(Res.string.login_connecting_button),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            } else {
                                Text(
                                    text = when {
                                        uiState.isReauth -> stringResource(Res.string.login_reconnect_button)
                                        uiState.serverType == ServerType.KAVITA -> stringResource(Res.string.login_connect_button)
                                        uiState.serverType == ServerType.CALIBRE_WEB -> stringResource(Res.string.login_connect_cwa)
                                        else -> stringResource(Res.string.login_add_opds_catalog)
                                    },
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }

                if (!uiState.isAddingServer) {
                    Spacer(modifier = Modifier.height(20.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            text = stringResource(Res.string.login_or_divider),
                            modifier = Modifier.padding(horizontal = 12.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outline,
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    if (uiState.isReauth) {
                        OutlinedButton(
                            onClick = onNavigateBack,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ),
                        ) {
                            Text(
                                text = stringResource(Res.string.login_continue_offline_button),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(Res.string.login_continue_offline_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        OutlinedButton(
                            onClick = onUseLocalOnly,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp),
                            enabled = !uiState.isLoading,
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.primary,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(Res.string.login_use_local_only_button),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = stringResource(Res.string.login_use_local_only_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginHeader(
    isReauth: Boolean,
    isAddingServer: Boolean = false,
    serverType: ServerType = ServerType.KAVITA,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            modifier = Modifier.size(60.dp),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = stringResource(Res.string.login_cd_brand_icon),
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }

        Text(
            text = stringResource(Res.string.login_brand_title),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )

        Text(
            text = when {
                isReauth -> stringResource(Res.string.login_reauth_title)
                isAddingServer -> stringResource(Res.string.login_add_server_title)
                serverType == ServerType.KAVITA -> stringResource(Res.string.login_title)
                serverType == ServerType.CALIBRE_WEB -> stringResource(Res.string.login_connect_cwa)
                else -> stringResource(Res.string.login_add_opds_catalog)
            },
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
        )

        Text(
            text = when {
                isReauth -> stringResource(Res.string.login_reauth_subtitle)
                serverType == ServerType.KAVITA -> stringResource(Res.string.login_subtitle)
                serverType == ServerType.CALIBRE_WEB ->
                    stringResource(Res.string.login_cwa_subtitle)
                else ->
                    stringResource(Res.string.login_opds_subtitle)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * A [TextFieldState] seeded from [initialText] that reports every user edit through [onTextChange].
 * The field owns the text after that; the view model only echoes it back, so nothing is pushed in.
 */
@Composable
private fun rememberReportingTextFieldState(
    initialText: String,
    onTextChange: (String) -> Unit,
): TextFieldState {
    val state = rememberTextFieldState(initialText)
    val currentOnTextChange by rememberUpdatedState(onTextChange)
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }
            .drop(1)
            .collect { currentOnTextChange(it) }
    }
    return state
}
