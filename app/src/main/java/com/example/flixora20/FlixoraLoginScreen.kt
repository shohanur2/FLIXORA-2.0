package com.example.flixora20

import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.launch

private val AuthGold = Color(0xFFD6AD45)
private val AuthGoldLight = Color(0xFFFFE7A0)

@Composable
internal fun FlixoraLoginScreen(
    onAuthenticated: (FlixoraAuthState) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isSignup by remember { mutableStateOf(false) }
    var awaitingOtp by remember { mutableStateOf(false) }
    var isForgotPassword by remember { mutableStateOf(false) }
    var awaitingRecoveryOtp by remember { mutableStateOf(false) }
    var recoveryEmail by remember { mutableStateOf("") }
    var recoveryOtp by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var otp by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var newPasswordVisible by remember { mutableStateOf(false) }
    var confirmNewPasswordVisible by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.login_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    listOf(Color.Black.copy(alpha = 0.22f), Color.Black.copy(alpha = 0.38f), Color.Black.copy(alpha = 0.56f))
                )
            )
        )
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "FLIXORA",
                style = MaterialTheme.typography.headlineLarge.copy(
                    brush = Brush.linearGradient(listOf(Color.White, AuthGoldLight, AuthGold)),
                    fontWeight = FontWeight.Black,
                    letterSpacing = 4.sp
                )
            )
            Text(
                if (awaitingRecoveryOtp) "RESET YOUR PASSWORD" else if (awaitingOtp) "VERIFY YOUR EMAIL" else if (isForgotPassword) "ACCOUNT RECOVERY" else if (isSignup) "CREATE YOUR ACCOUNT" else "WELCOME BACK",
                color = AuthGoldLight,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp,
                modifier = Modifier.padding(top = 9.dp, bottom = 24.dp)
            )
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color.White.copy(alpha = 0.13f), Color(0xFFB9A06A).copy(alpha = 0.055f), Color.White.copy(alpha = 0.075f))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(22.dp))
                    .padding(20.dp)
            ) {
                if (awaitingRecoveryOtp) {
                    Text("Set a new password", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Enter the recovery code sent to $recoveryEmail, then choose a new password.", color = Color.LightGray, fontSize = 13.sp, modifier = Modifier.padding(top = 7.dp, bottom = 18.dp))
                    AuthField("8-digit recovery code", recoveryOtp, { recoveryOtp = it.filter(Char::isDigit).take(8) }, keyboard = KeyboardType.Number)
                    AuthField("New password (minimum 8 characters)", newPassword, { newPassword = it }, newPasswordVisible, KeyboardType.Password, onTogglePassword = { newPasswordVisible = !newPasswordVisible })
                    AuthField("Confirm new password", confirmNewPassword, { confirmNewPassword = it }, confirmNewPasswordVisible, KeyboardType.Password, onTogglePassword = { confirmNewPasswordVisible = !confirmNewPasswordVisible })
                    AuthButton("VERIFY & UPDATE PASSWORD", busy || recoveryOtp.length != 8 || newPassword.length < 8 || newPassword != confirmNewPassword) {
                        busy = true
                        error = null
                        scope.launch {
                            val result = FlixoraAuthRepository.verifyPasswordResetOtpAndUpdate(
                                context, recoveryEmail, recoveryOtp, newPassword
                            )
                            busy = false
                            result.onSuccess(onAuthenticated).onFailure {
                                error = it.message ?: "Password reset failed. Please try again."
                            }
                        }
                    }
                    Text(
                        "Back to Login",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                            isForgotPassword = false
                            awaitingRecoveryOtp = false
                            error = null
                            notice = null
                        }.padding(top = 18.dp)
                    )
                } else if (awaitingOtp) {
                    Text("Check your Gmail", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("Enter the verification code sent to $email", color = Color.LightGray, fontSize = 13.sp, modifier = Modifier.padding(top = 7.dp, bottom = 18.dp))
                    AuthField("8-digit verification code", otp, { otp = it.filter(Char::isDigit).take(8) }, keyboard = KeyboardType.Number)
                    AuthButton("VERIFY & CONTINUE", busy || otp.length != 8) {
                        busy = true
                        error = null
                        scope.launch {
                            val result = FlixoraAuthRepository.verifySignupOtp(context, email, username, otp)
                            busy = false
                            result.onSuccess(onAuthenticated).onFailure { error = it.message ?: "Code verification failed." }
                        }
                    }
                    Text("Use the code from the FLIXORA verification email.", color = Color(0xFFE0E0E0), fontSize = 11.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                    Text(
                        "Resend code",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable(enabled = !busy) {
                            busy = true
                            error = null
                            scope.launch {
                                val result = FlixoraAuthRepository.resendSignupOtp(email)
                                busy = false
                                result.onSuccess { notice = "A new verification code was requested. Check Inbox and Spam." }
                                    .onFailure { error = it.message ?: "Could not resend the code." }
                            }
                        }.padding(top = 14.dp)
                    )
                    Text(
                        "Back to Sign Up",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                            awaitingOtp = false
                            error = null
                            notice = null
                        }.padding(top = 12.dp)
                    )
                } else if (isForgotPassword) {
                    Text("Forgot password?", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Enter the Gmail linked to your FLIXORA account. We will send a recovery code.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp, bottom = 16.dp))
                    AuthField("Gmail / Email address", recoveryEmail, { recoveryEmail = it }, keyboard = KeyboardType.Email)
                    AuthButton("SEND RECOVERY CODE", busy || !recoveryEmail.contains("@")) {
                        busy = true
                        error = null
                        scope.launch {
                            val result = FlixoraAuthRepository.sendPasswordResetOtp(recoveryEmail)
                            busy = false
                            result.onSuccess {
                                awaitingRecoveryOtp = true
                                notice = "Recovery code sent. Check your inbox and Spam folder."
                            }.onFailure { error = it.message ?: "Could not send recovery code." }
                        }
                    }
                    Text(
                        "Back to Login",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                            isForgotPassword = false
                            error = null
                            notice = null
                        }.padding(top = 18.dp)
                    )
                } else if (isSignup) {
                    Text("Sign up", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Create an account with your email and password.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp, bottom = 16.dp))
                    AuthField("Username (3–24 characters)", username, { username = it.filter { c -> c.isLetterOrDigit() || c == '_' }.take(24) })
                    AuthField("Gmail / Email address", email, { email = it }, keyboard = KeyboardType.Email)
                    AuthField("Password", password, { password = it }, passwordVisible, KeyboardType.Password, onTogglePassword = { passwordVisible = !passwordVisible })
                    AuthField("Confirm password", confirmPassword, { confirmPassword = it }, confirmPasswordVisible, KeyboardType.Password, onTogglePassword = { confirmPasswordVisible = !confirmPasswordVisible })
                    AuthButton("CREATE ACCOUNT", busy || username.length < 3 || !email.contains("@") || password.length < 8 || password != confirmPassword) {
                        busy = true
                        error = null
                        scope.launch {
                            val result = FlixoraAuthRepository.signUp(context, username, email, password)
                            busy = false
                            result.onSuccess {
                                awaitingOtp = true
                                notice = "Verification code sent. Check your inbox and Spam folder."
                            }.onFailure { failure ->
                                val message = failure.message ?: "Could not create account."
                                if (message.contains("already registered", true) ||
                                    message.contains("already exists", true) ||
                                    message.contains("already been registered", true)
                                ) {
                                    val resend = FlixoraAuthRepository.resendSignupOtp(email)
                                    resend.onSuccess {
                                        awaitingOtp = true
                                        notice = "This email already has an account awaiting verification. A new code was requested."
                                    }.onFailure { resendFailure ->
                                        error = resendFailure.message ?: message
                                    }
                                } else {
                                    error = message
                                }
                            }
                        }
                    }
                    Text(
                        "Already have an account?  Login",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                            isSignup = false
                            error = null
                            notice = null
                        }.padding(top = 18.dp)
                    )
                } else {
                    Text("Login", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Continue with your username or email.", color = Color.LightGray, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp, bottom = 16.dp))
                    AuthField("Username or Email", identifier, { identifier = it }, keyboard = KeyboardType.Email)
                    AuthField("Password", password, { password = it }, passwordVisible, KeyboardType.Password, onTogglePassword = { passwordVisible = !passwordVisible })
                    AuthButton("LOGIN", busy || identifier.isBlank() || password.isBlank()) {
                        busy = true
                        error = null
                        scope.launch {
                            val result = FlixoraAuthRepository.login(context, identifier, password)
                            busy = false
                            result.onSuccess(onAuthenticated).onFailure { error = it.message ?: "Login failed." }
                        }
                    }
                    Text(
                        "Forgot Password?",
                        color = AuthGoldLight,
                        fontSize = 12.sp,
                        modifier = Modifier.align(Alignment.End).clickable {
                            isForgotPassword = true
                            recoveryEmail = if (identifier.contains("@")) identifier else ""
                            error = null
                            notice = null
                        }.padding(top = 12.dp, bottom = 4.dp)
                    )
                    Text(
                        "Don't have an account?",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 18.dp)
                    )
                    Text(
                        "Sign-up",
                        color = AuthGoldLight,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.CenterHorizontally).clickable {
                            isSignup = true
                            password = ""
                            confirmPassword = ""
                            error = null
                            notice = null
                        }.padding(top = 3.dp)
                    )
                }

                if (busy) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
                        color = AuthGold,
                        trackColor = Color(0xFF494033)
                    )
                }
                error?.let {
                    Text(it, color = Color(0xFFFF8C82), fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                }
                notice?.let {
                    Text(it, color = AuthGoldLight, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                }
            }

            if (!awaitingOtp) {
                Text(
                    "CONTINUE AS GUEST",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(top = 22.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xAA292929))
                        .clickable(enabled = !busy) {
                            onAuthenticated(FlixoraAuthRepository.continueAsGuest(context))
                        }
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                )
            }
            Text(
                "By continuing, you agree to use FLIXORA responsibly.",
                color = Color(0xFFB5B5B5),
                fontSize = 10.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 20.dp)
            )
        }
    }
}

@Composable
private fun AuthField(
    hint: String,
    value: String,
    onValueChange: (String) -> Unit,
    showPassword: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    onTogglePassword: (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
        singleLine = true,
        placeholder = { Text(hint, color = Color(0xFFE0E0E0), fontSize = 13.sp) },
        visualTransformation = if (keyboard == KeyboardType.Password && !showPassword) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (keyboard == KeyboardType.Password && onTogglePassword != null) {
            {
                IconButton(onClick = onTogglePassword) {
                    Canvas(Modifier.size(22.dp)) {
                        val strokeWidth = 1.7.dp.toPx()
                        val eye = Path().apply {
                            moveTo(size.width * 0.08f, size.height * 0.5f)
                            cubicTo(size.width * 0.28f, size.height * 0.16f, size.width * 0.72f, size.height * 0.16f, size.width * 0.92f, size.height * 0.5f)
                            cubicTo(size.width * 0.72f, size.height * 0.84f, size.width * 0.28f, size.height * 0.84f, size.width * 0.08f, size.height * 0.5f)
                            close()
                        }
                        drawPath(eye, AuthGoldLight, style = Stroke(width = strokeWidth))
                        drawCircle(
                            color = AuthGoldLight,
                            radius = size.minDimension * 0.13f,
                            center = Offset(size.width / 2f, size.height / 2f)
                        )
                        if (!showPassword) {
                            drawLine(
                                color = AuthGoldLight,
                                start = Offset(size.width * 0.18f, size.height * 0.82f),
                                end = Offset(size.width * 0.82f, size.height * 0.18f),
                                strokeWidth = strokeWidth
                            )
                        }
                    }
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = KeyboardCapitalization.None,
            autoCorrect = false
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Color.White,
            unfocusedTextColor = Color.White,
            focusedBorderColor = AuthGold,
            unfocusedBorderColor = Color(0xFF686868),
            cursorColor = AuthGold,
            focusedContainerColor = Color(0xF51A1A1A),
            unfocusedContainerColor = Color(0xF01A1A1A)
        ),
        shape = RoundedCornerShape(12.dp),
        textStyle = MaterialTheme.typography.bodyLarge.copy(
            color = Color.White,
            fontSize = 16.sp,
            letterSpacing = 0.2.sp
        )
    )
}

@Composable
private fun AuthButton(text: String, disabled: Boolean, onClick: () -> Unit) {
    val transition = rememberInfiniteTransition(label = "auth-button-gold-shine")
    val shine by transition.animateFloat(
        initialValue = -260f,
        targetValue = 760f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400),
            repeatMode = RepeatMode.Restart
        ),
        label = "auth-button-gold-shine-offset"
    )
    Box(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (disabled) Brush.linearGradient(listOf(Color(0xFF62512D), Color(0xFF51452E)))
                else Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF9C7426),
                        Color(0xFFFFE7A0),
                        Color(0xFFD6AD45),
                        Color(0xFFFFF4C7),
                        Color(0xFF9C7426)
                    ),
                    start = Offset(shine, 0f),
                    end = Offset(shine + 260f, 70f)
                )
            )
            .border(1.dp, AuthGoldLight.copy(alpha = if (disabled) 0.25f else 0.75f), RoundedCornerShape(12.dp))
            .clickable(enabled = !disabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = if (disabled) Color(0xFFBDB5A2) else Color(0xFF17120A),
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 1.sp
        )
    }
}
