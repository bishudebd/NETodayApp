package com.example.network

import kotlinx.serialization.SerializationException
import retrofit2.Response
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

object WordPressErrorMapper {

    fun isInvalidPageNumber(response: Response<*>): Boolean {
        if (response.code() != 400) return false
        val body = parseErrorBody(response)
        return body?.code == "rest_post_invalid_page_number"
    }

    fun mapHttpError(response: Response<*>, contextLabel: String = "updates"): String {
        val code = response.code()
        val wpBody = parseErrorBody(response)
        return when {
            wpBody?.code == "rest_post_invalid_page_number" ->
                "You have reached the end of available $contextLabel."
            code == 404 ->
                "The requested $contextLabel could not be found on NEToday.in."
            code == 429 ->
                "NEToday.in is receiving high traffic right now. Please try again in a moment."
            code in 500..599 ->
                "NEToday.in is temporarily unavailable (HTTP $code). Please pull to refresh shortly."
            else ->
                "Unable to load $contextLabel from NEToday.in (HTTP $code)."
        }
    }

    fun mapThrowable(throwable: Throwable, contextLabel: String = "updates"): String {
        return when (throwable) {
            is UnknownHostException, is ConnectException ->
                "No internet connection. Showing offline cache when available — connect to sync live $contextLabel."
            is SocketTimeoutException ->
                "Connection to NEToday.in timed out. Please tap Retry to check again."
            is SSLException ->
                "Secure connection to NEToday.in could not be verified. Check your network or device clock."
            is SerializationException ->
                "Received an unexpected format while reading $contextLabel from NEToday.in."
            is IOException ->
                "Network interrupted while loading $contextLabel. Please try again."
            else ->
                throwable.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to load $contextLabel from NEToday.in."
        }
    }

    private fun parseErrorBody(response: Response<*>): WpApiErrorBody? {
        return runCatching {
            val raw = response.errorBody()?.string()?.takeIf { it.isNotBlank() } ?: return null
            NetworkClient.json.decodeFromString<WpApiErrorBody>(raw)
        }.getOrNull()
    }
}
