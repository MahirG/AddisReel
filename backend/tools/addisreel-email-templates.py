#!/usr/bin/env python3
"""Generate the Supabase Management API patch. No credentials are read or printed."""
import json
logo = "https://addisreel-brand.eddieaman475.workers.dev/v1/addisreel-icon.png"
greet = "{{ if .Data.first_name }}{{ .Data.first_name }}{{ else }}dear friend{{ end }}"
code = '<div style="background:#101318;border:1px solid #404854;border-radius:12px;padding:22px 8px;text-align:center;font: bold 30px monospace;letter-spacing:4px;color:#d6e2f4">{{ .Token }}</div><p>Valid for 10 minutes. Never share your code.</p>'
def link(label):
    return '<p><a href="{{ .ConfirmationURL }}" style="display:inline-block;background:#d6e2f4;color:#101318;text-decoration:none;font-weight:bold;padding:14px 22px;border-radius:10px">'+label+'</a></p>'
def template(title, message, action="", security=False):
    warning = "If you did not make this change, review your account immediately." if security else "If you did not request this email, you can safely ignore it."
    return f"""<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body style="margin:0;background:#101318;color:#f4f6fa;font:15px Arial,sans-serif"><table role="presentation" width="100%" cellspacing="0" cellpadding="0"><tr><td align="center" style="padding:24px 12px"><table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="max-width:480px;background:#1b2028;border:1px solid #343a44;border-radius:18px"><tr><td style="padding:26px 22px"><table role="presentation" cellspacing="0" cellpadding="0"><tr><td style="padding-right:12px"><img src="{logo}" width="44" height="44" alt="AddisReel" style="display:block;border:0"></td><td style="font-size:26px;font-weight:bold;color:#f4f6fa">Addis<span style="color:#ff343b">Reel</span></td></tr></table><table role="presentation" width="100%" cellspacing="0" cellpadding="0" style="margin:20px 0"><tr><td height="3" bgcolor="#078930"></td><td bgcolor="#FCDD09"></td><td bgcolor="#DA121A"></td></tr></table><p style="font-size:17px">ሰላም, {greet}! 👋</p><h1 style="font-size:24px;line-height:1.3">{title}</h1><p style="line-height:1.6;color:#c5cfdd">{message}</p>{action}<p style="font-size:13px;color:#c5cfdd;line-height:1.6">{warning}</p><hr style="border:0;border-top:1px solid #343a44;margin:24px 0"><p style="line-height:1.6">እናመሰግናለን!<br>With warmth, the AddisReel team ❤️<br>መልካም ቀን!</p><p style="font-size:12px;color:#a7b4c6">AddisReel · Cinema, your way.</p></td></tr></table></td></tr></table></body></html>"""
flows = {
    "confirmation": ("ሰላም! Welcome to AddisReel 🔥", "Welcome to your cinema!", "We're happy you're here. Enter your code in AddisReel to get started.", code),
    "magic_link": ("Welcome back! Your AddisReel code 🎬", "Good to see you again!", "Enter your code in AddisReel to sign in securely.", code),
    "reauthentication": ("🔐 Let's keep your AddisReel account safe", "One quick security check", "Enter the verification code to confirm it's you.", code),
    "recovery": ("❤️ Let's get you back into AddisReel", "Ready to recover your account?", "Use the secure link below to continue account recovery.", link("Recover account")),
    "invite": ("🎬 You're invited to AddisReel!", "Come join us!", "Accept your invitation to discover cinema your way.", link("Accept invitation")),
    "email_change": ("📩 Confirm your new AddisReel email", "A quick confirmation", "Confirm the email address change you requested.", link("Confirm email")),
}
notices = {
    "password_changed":"Your password was changed",
    "email_changed":"Your email address was changed",
    "phone_changed":"Your phone number was changed",
    "mfa_factor_enrolled":"A new security method was added",
    "mfa_factor_unenrolled":"A security method was removed",
    "identity_linked":"A sign-in method was linked",
    "identity_unlinked":"A sign-in method was removed",
}
payload={}
for key,(subject,title,message,action) in flows.items():
    payload["mailer_subjects_"+key]=subject
    payload["mailer_templates_"+key+"_content"]=template(title,message,action)
for key,message in notices.items():
    payload["mailer_subjects_"+key+"_notification"]="🔐 AddisReel security: "+message
    payload["mailer_templates_"+key+"_notification_content"]=template("Keeping you informed",message+".",security=True)
    payload["mailer_notifications_"+key+"_enabled"]=True
print(json.dumps(payload,ensure_ascii=False))
