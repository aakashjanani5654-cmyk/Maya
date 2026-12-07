# MAYA v2 – setup notes (Vivo Y21 / Android 12)

v2: ring-HUD intro (M.A.Y.A style reference), bottom wake badge + mic wave + live text, instant show on "Maya", mic-permission crash fix, new commands (torch, volume, lock, screenshot, recents, notifications), real AI error shown, key sent via header.


## Build (PC illa)
1. GitHub-la repo create pannunga, indha folder-oda *contents*-ah upload pannunga (`.github` folder-um sethu).
2. Actions -> Build APK -> Run workflow -> `jarvis-apk` artifact download -> install.
3. Kotlin code-ah Android API 33 stubs-oda compile check pannirukken (error illa). Gradle/AGP build real device-la verify aagala - Actions fail aanaa error log anuppunga, fix pannuren.

## First run
1. App open -> Iron Man intro (tap = skip).
2. **Keys** -> Gemini key paste (aistudio.google.com/apikey -> Create API key). 3 slots; Groq (free) / OpenAI optional fallback.
3. **Access** -> Maya Control ON. **Overlay** ON. **Battery** -> Unrestricted.
4. **Start** -> permissions allow (mic, phone, contacts, SMS, media, Bluetooth).
5. **Logo** -> unga logo select pannunga (bottom floating badge-la varum).
6. Phone reboot aanaa: app open panni **Start** thirumba press pannunga (Android 12 boot-la mic service start panna vidaadhu). Reminders reboot-ku apram kooda work aagum.

## Commands (examples)
- Call: "Hey Maya, Akash ku call pannu speaker la" | "yaar call panranga" | "call attend pannu" | "call reject pannu" | "call cut pannu" | "call la mute pannu" | "speaker la podu" | "bluetooth ku maathu"
- Video: "video pause pannu" | "video play pannu" | "youtube 10 sec forward / backward" | "video mute"
- Maya control: "pause / mute / stop" (silent) -> "unhold / unmute / unstop" | "exit / quit" (direct exit)
- Search: "youtube la <song> search pannu" | "google la <topic> search pannu" | "playstore la <app> install pannu"
- Settings: "otg on pannu" | "wifi off pannu" | "bluetooth on pannu" | "mobile data on pannu"
- WhatsApp text: "Akash ku whatsapp la enna panra nu type pannu" (Tanglish-ah maathi preview solli "aama" sonna dhaan send)
- Files: "photo / video / audio / pdf akash ku whatsapp la send pannu"
- Share screen: "indha screen gemini ku share pannu" | "screen la enna irukku"
- Type: "indha text english la type pannu" (focused text box-la type aagum)
- Reminder: "anji manikku cloud ku poganum nu remind pannu" | "10 minutes la ..." | "5:30 pm ..."
- Memory: "memory add ..." | "memory kaatu" | "forget ..." | Maya thaanaaga facts-ah kathukkum (Memory button-la paakalam)
- Misc: "unlock" (PIN/fingerprint prompt) | "time enna" | "battery evlo"

## Keys
Keys-ah app-la **Keys** panel-la paste pannunga. Code/GitHub-la hardcode pannaadheenga (public repo-na leak aagum). Chat-la share panna keys-ah aistudio-la delete panni puthusa create pannunga.

## Honest limits
- Wake word: audio-level gate + Android speech recognition. Dedicated neural wake-word illa; battery/false trigger Vivo Y21-la test pannunga.
- Voice-match unlock: Android-la voice vachu lock bypass panna mudiyaadhu. "unlock" sonna screen on aagi PIN/fingerprint screen varum - neenga dhaan unlock pannanum.
- Wi-Fi/Bluetooth/Data/OTG: Accessibility vachu switch-ah click pannum. Vivo screen text maarina fail aagalaam -> "kidaikkala" nu sollum.
- YouTube 10 sec seek: screen-la double-tap simulate pannum (YouTube player screen-la irukkanum).
- "Selected photo": app gallery selection-ah paakka mudiyaadhu; latest photo / last uploaded file anuppum.
- Offline: phone commands + time/battery. Local AI model illa (Y21-la lag aagum). Offline speech-ku Google speech offline language pack download pannunga.
- Multiple Gemini keys quota-vai increase pannaadhu (fallback mattum).


## v2.1 accessibility-first additions
- Spoken screen reader command: "Hey Maya, read screen" / "screen read".
- Voice navigation: "go back", "go home", "open notifications", "open quick settings", "recent apps".
- Voice scrolling: "scroll down" / "scroll up".
- Voice target activation: "tap <visible button name>".
- Help: "what can I say"; repeat: "repeat".
- The app Gradle file is formatted as multi-line Kotlin DSL and omits an explicit applicationId; Android defaults it to the namespace. This prevents duplicate applicationId text being injected by some hosted builders.
- A pinned Gradle 8.5 bootstrap launcher is included for build environments that require a `gradlew` file.

## Important accessibility setup
Android does not let an app silently enable its own Accessibility Service or microphone permission. A trusted helper may need to do the one-time setup with you:
1. Turn on Android TalkBack first if you need spoken guidance while navigating Settings.
2. Grant Jarvis microphone permission.
3. In Settings > Accessibility > Downloaded/Installed apps, enable "Maya Control".
4. Allow overlay only if you want the floating badge.
After that, voice commands can navigate supported Android screens. Some secure screens, payment screens, password fields, and apps that block accessibility actions cannot be controlled. Never speak or share PINs, passwords, or banking OTPs. Maya cannot bypass the phone lock or provide unrestricted control of every app.
