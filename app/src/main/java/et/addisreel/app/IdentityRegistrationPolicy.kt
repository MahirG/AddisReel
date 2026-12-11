package et.addisreel.app

internal object IdentityRegistrationPolicy {
    const val MIN_PASSWORD = 8
    const val MAX_USERNAME = 10
    fun cleanUsername(value:String):String = value.lowercase(java.util.Locale.ROOT).filter{it in 'a'..'z'||it in '0'..'9'}.take(MAX_USERNAME)
    fun validUsername(value:String):Boolean = value.length in 1..MAX_USERNAME && value==cleanUsername(value)
    fun validRegistration(first:String,last:String,username:String,email:String,phone:String):Boolean =
        validName(first)&&validName(last)&&validUsername(username)&&validEmail(email)&&normalizedPhone(phone)!=null
    fun cleanName(value:String)=value.trim().filterNot{it.isISOControl()}.take(60)
    fun validName(value:String)=cleanName(value).any{it.isLetter()}
    fun validEmail(value:String):Boolean {
        val email=value.trim()
        return email.length<=254 && Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$").matches(email)
    }
    fun normalizedPhone(value:String):String? {
        val digits=value.trim().filterNot{it==' '||it=='-'||it=='('||it==')'}
        if(digits.isEmpty())return ""
        val national=when {
            digits.startsWith("+251")->digits.drop(4)
            digits.startsWith("251")->digits.drop(3)
            digits.startsWith("0")->digits.drop(1)
            else->digits
        }
        return if(Regex("[79][0-9]{8}").matches(national))"+251"+national else null
    }
    fun validDetails(first:String,father:String,grandfather:String,email:String,phone:String)=
        validName(first)&&(father.isBlank()||validName(father))&&(grandfather.isBlank()||validName(grandfather))&&validEmail(email)&&normalizedPhone(phone)!=null
    // Preserve leading zeroes; accept a single unambiguous code, not arbitrary digits from an email.
    fun normalizeOtp(input:String):String {
        val cleaned=input.trim().map{ ch -> if(ch.isDigit()) ('0'.code+ch.digitToInt()).toChar() else ch }.joinToString("")
        if(cleaned.all{it.isDigit()||it.isWhitespace()||it=='-'||it=='\u200B'||it=='\u200E'||it=='\u200F'||it=='\uFEFF'}){
            return cleaned.filter{it in '0'..'9'}.takeIf{it.length<=10}.orEmpty()
        }
        val matches=Regex("(?<![0-9])[0-9]{6,10}(?![0-9])").findAll(cleaned).map{it.value}.distinct().toList()
        return matches.singleOrNull().orEmpty()
    }
    fun validOtp(code:String)=code.length in 6..10&&code.all{it in '0'..'9'}
    fun verificationMessage(status:Int,code:String):String=when {
        status==429 || code=="over_request_rate_limit" || code=="over_email_send_rate_limit" -> "Too many requests. Wait before requesting a new code."
        code=="otp_expired" -> "This code is expired or already used. Request a new code and use the latest email."
        code=="otp_disabled" -> "Email-code verification is unavailable. Contact support."
        status==409 -> "Could not establish your account session. Try signing in again."
        status>=500 -> "Verification service unavailable. Try again."
        else -> "Code not accepted. Check the latest email or request a new code."
    }
    fun terminalRefreshFailure(status:Int,code:String):Boolean =
        status==401 || (status in 400..403 && code in setOf("refresh_token_not_found","refresh_token_already_used","session_not_found","session_expired","invalid_grant","user_not_found","user_banned","bad_jwt"))
    fun passwordVerificationExpired(status:Int,code:String):Boolean = status==401 || code in setOf("reauthentication_needed","session_expired","session_not_found","bad_jwt")
    fun validPassword(password:String,confirmation:String)=password.length>=MIN_PASSWORD&&password.length<=128&&password==confirmation&&password.isNotBlank()
}
