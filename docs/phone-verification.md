# Phone verification (VER-01)

Members verify their phone number with a 6-digit code sent by **WhatsApp**, with **SMS** as the
fallback. A verified number shows "Phone verified" on the member's listings and shop page, and it
is required for the Verified pro badge (`PRO_REQUIRE_VERIFIED_PHONE`, `true` by default).

Nothing has to be set for the site to run: with no provider configured, the verification screens
are hidden and the Pro badge does not ask for a verified number.

## How it works

- `GET /users/me/phone/verification`: what can be done (channels, current number, verified or not,
  the code waiting to be typed).
- `POST /users/me/phone/verification` (`{ "channel": "WHATSAPP" | "SMS", "phone"?: "+216…" }`):
  sends a code to the current number, or to a new number (a change of number). `202`.
- `POST /users/me/phone/verification/confirm` (`{ "code": "123456" }`): the number becomes the
  verified number of the account.
- Codes: 6 digits from `SecureRandom`, stored as a SHA-256 hash only, valid 10 minutes, 5 attempts.
  A new code can be asked for after 60 seconds, at most 3 per number per hour and 10 per account
  per day (`soukly.user.otp.*`). Old rows are purged after 2 days (03:45 UTC every night).
- A number can be the verified number of one active account only (`phone-taken`).
- A verified member changes their number through a code sent to the new one: `PATCH /users/me`
  refuses a new `phone` with `phone.verification-required`.
- Codes and full numbers are never logged; logs show `+216 •• ••• 456`.

## WhatsApp (Meta WhatsApp Cloud API)

Done once, in the Soukly business portfolio (the same one as the Facebook Page):

1. In [Meta for Developers](https://developers.facebook.com/apps), add the **WhatsApp** product to
   the Soukly app and link a WhatsApp Business Account.
2. Add the sending phone number (a number that is not used in the WhatsApp app) and verify it.
   Copy its **Phone number ID** → `WHATSAPP_PHONE_NUMBER_ID`.
3. In WhatsApp Manager, create a message template named `soukly_code`, category
   **Authentication**, with a **Copy code** button, in French (`fr`), Arabic (`ar`) and English
   (`en`). Meta writes the text of authentication templates itself; tick "Add security
   recommendation" and an expiry of 10 minutes. Wait for approval → `WHATSAPP_OTP_TEMPLATE`.
4. In Business settings → System users, create a system user (admin), give it the WhatsApp
   account with full control, and generate a token that never expires with
   `whatsapp_business_messaging` and `whatsapp_business_management` → `WHATSAPP_ACCESS_TOKEN`.
5. Add a payment method to the WhatsApp Business Account (authentication messages are paid).

The code is sent as `POST https://graph.facebook.com/{META_GRAPH_VERSION}/{phone-number-id}/messages`
with the template, the code as the body parameter and as the parameter of the copy-code button.

To confirm with Sofien's account (the developer documentation could not be opened from the build
sandbox): the exact template fields shown by WhatsApp Manager, the price of an authentication
message to Tunisia (a third-party price list gives about USD 0.004), and that the Graph version
`v26.0` is still current.

## SMS (Twilio)

1. Create a [Twilio](https://www.twilio.com) account and upgrade it (trial accounts only send to
   verified numbers).
2. In Messaging → Settings → Geo permissions, allow **Tunisia**.
3. Copy the **Account SID** and **Auth token** → `SMS_ACCOUNT_SID`, `SMS_AUTH_TOKEN`. An API key
   can be used instead of the auth token: its SID in `SMS_API_KEY_SID`, its secret in
   `SMS_AUTH_TOKEN`.
4. `SMS_FROM`: an alphanumeric sender (`Soukly`, if allowed for Tunisia), a Twilio number, or a
   Messaging Service SID (`MG…`).

To confirm: whether Tunisia accepts an alphanumeric sender without registration, and the price per
SMS (about USD 0.5 on Twilio's price list). Another provider can replace Twilio later by adding an
`OtpSender`.

## Setting it on the VM

Add the variables to `/opt/soukly/{dev,prod}/.env` (see the table in
[infra/vm/README.md](../infra/vm/README.md)), then run `deploy-dev` or `deploy-prod`. The
user-service log says at start which channels are on (`Phone verification by one-time code through [WHATSAPP, SMS]`).

Before going live, test with real numbers of the three networks (Ooredoo, Orange, Tunisie Telecom),
both channels.
