# Phone verification (VER-01)

Members may verify their phone number, for free, by **sending a WhatsApp message** to the Soukly
number. It is optional (Sofien, 2026-12-29): a verified number only shows "Phone verified" next to
the number in the contact sheet, on the member's listings and on their shop page. Soukly runs with
the WhatsApp way only: SMS is not set up. The SMS code and the WhatsApp template code are still in
the code, off while their variables are empty, should they ever be wanted. The Verified pro badge
can be made to require a verified number with `PRO_REQUIRE_VERIFIED_PHONE=true` (`false` by
default).

Nothing has to be set for the site to run: with no provider configured, the verification screens
are hidden and the Pro badge does not ask for a verified number.

## The free way: a WhatsApp message from the member

1. The member taps **Verify with WhatsApp (free)**: `POST /users/me/phone/verification/whatsapp`
   (`{ "phone"?: "+216…" }` for a change of number) answers the status with `link`, a short code
   such as `SK-7KQ2M9`, valid 30 minutes. Tapping again gives the same code while it works; at most
   20 codes per account per day.
2. **Open WhatsApp** opens `https://wa.me/<WHATSAPP_LINK_NUMBER>?text=…` with the message typed in
   ("Bonjour Soukly ! Mon code de vérification : SK-7KQ2M9"); the member presses Send.
3. Meta calls the webhook `POST /api/users/whatsapp/webhook`, signed with the app secret
   (`X-Hub-Signature-256`). user-service finds the code in the text and checks that **the number that
   sent it** (`from`, given by WhatsApp) is the number it was asked for. That number becomes the
   verified number of the account (the new number, for a change of number).
4. The page reads the status every 3 seconds (and at once when the member comes back from WhatsApp)
   and goes back to the profile with "Number verified."

The code is not a secret: only the WhatsApp of that number can use it. A code sent from another
number, an expired code or a number verified by another account changes nothing. With
`WHATSAPP_LINK_REPLY=true` Soukly also answers in WhatsApp (verified, other number, expired, taken),
a free-form text inside the 24-hour customer service window.

Cost: messages received by the Cloud API are free. The optional replies are service messages, free
inside the customer service window; a third-party source says that since October 2026 they are
free up to 1,000 per number per month, then paid: **to confirm** on Meta's
[pricing page](https://developers.facebook.com/docs/whatsapp/pricing), which the build sandbox could
not open. This is why replies are off by default.

A member who hides their number behind a WhatsApp username (Meta's business-scoped user ids) sends a
message without a phone number: nothing is verified, and the page offers the SMS code.

## The codes typed on the page (SMS, WhatsApp template)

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

## Setting up the free WhatsApp link

Done once, in the Soukly business portfolio (the same one as the Facebook Page), in the Soukly Meta
app:

1. In [Meta for Developers](https://developers.facebook.com/apps), add the **WhatsApp** product to
   the Soukly app and link a WhatsApp Business Account.
2. Add the Soukly phone number (a number that is not used in the WhatsApp app) and verify it by SMS
   or call. Its digits with the country code → `WHATSAPP_LINK_NUMBER` (for example `21650123456`).
3. WhatsApp → Configuration → Webhook: callback URL `https://soukly.tn/api/users/whatsapp/webhook`
   (`https://dev.soukly.tn/…` for dev), verify token = a long random string → also
   `WHATSAPP_WEBHOOK_VERIFY_TOKEN`. Then subscribe to the **messages** field.
4. The app secret (App settings → Basic) is already `META_APP_SECRET`, shared with
   social-publisher; `WHATSAPP_APP_SECRET` overrides it if WhatsApp is on another app.
5. Optional replies: a system user token with `whatsapp_business_messaging` →
   `WHATSAPP_ACCESS_TOKEN`, the **Phone number ID** → `WHATSAPP_PHONE_NUMBER_ID`, and
   `WHATSAPP_LINK_REPLY=true`.

No message template and no payment method are needed for the free way.

To confirm with Sofien's account: the webhook payload fields (`entry[].changes[].value.messages[]`
with `from`, `type: text`, `text.body`, as handled here) and that an unpublished app in development
mode receives messages from any number (otherwise the app has to be published, which needs no app
review for a business's own number).

## WhatsApp template codes (paid, optional)

Only when `WHATSAPP_OTP_TEMPLATE` is set; empty by default since the free way exists. Done once:

1. In [Meta for Developers](https://developers.facebook.com/apps), add the **WhatsApp** product to
   the Soukly app and link a WhatsApp Business Account.
2. Add the sending phone number (a number that is not used in the WhatsApp app) and verify it.
   Copy its **Phone number ID** → `WHATSAPP_PHONE_NUMBER_ID`.
3. In WhatsApp Manager, create a message template named `soukly_code`, category
   **Authentication**, with a **Copy code** button, in French (`fr`), Arabic (`ar`) and English
   (`en`). Meta writes the text of authentication templates itself; tick "Add security
   recommendation" and an expiry of 10 minutes. Wait for approval → `WHATSAPP_OTP_TEMPLATE`
   (empty: no template codes).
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
user-service log says at start which ways are on (`Phone verification by WhatsApp message to the
Soukly number is on`, `Phone verification by one-time code through [SMS]`).

Before going live, test with real numbers of the three networks (Ooredoo, Orange, Tunisie Telecom),
both channels.
