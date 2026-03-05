package com.simats.smartengrave.network

import retrofit2.Call
import retrofit2.http.Body
import retrofit2.http.POST

// Data Models matching Backend exactly
data class SignupRequest(
    val full_name: String,
    val email: String,
    val password: String,
    val confirm_password: String
)

data class LoginRequest(
    val email: String,
    val password: String
)

data class ForgotPasswordRequest(
    val email: String
)

data class VerifyOtpRequest(
    val email: String,
    val otp: String
)

data class ResetPasswordRequest(
    val reset_token: String,
    val new_password: String,
    val confirm_password: String
)

data class User(
    val id: Int,
    val full_name: String,
    val email: String
)

data class BaseResponse(
    val status: String,
    val message: String
)

data class AuthResponse(
    val status: String,
    val message: String,
    val user: User? = null
)

data class VerifyOtpResponse(
    val status: String,
    val message: String,
    val reset_token: String? = null
)

interface ApiService {
    @POST("signup")
    fun signup(@Body request: SignupRequest): Call<AuthResponse>

    @POST("login")
    fun login(@Body request: LoginRequest): Call<AuthResponse>

    @POST("forgot-password")
    fun forgotPassword(@Body request: ForgotPasswordRequest): Call<BaseResponse>

    @POST("verify-otp")
    fun verifyOtp(@Body request: VerifyOtpRequest): Call<VerifyOtpResponse>

    @POST("reset-password")
    fun resetPassword(@Body request: ResetPasswordRequest): Call<BaseResponse>
}
