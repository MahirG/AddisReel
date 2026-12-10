package et.addisreel.app

internal object IdentityRegistrationPolicy {
    const val MIN_PASSWORD = 15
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
    fun validPassword(password:String,confirmation:String)=password.length>=MIN_PASSWORD&&password.length<=128&&password==confirmation&&password.isNotBlank()
}
