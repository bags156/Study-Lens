# Study Lens for Android

Point your phone at a practice question and hold steady. Gemma 4, running entirely on the phone,
reads it and shows the answer, why it's right, why the other choices are wrong, and the rule behind it.

Built for the IRS Enrolled Agent exam (Parts 1–3) and the CPA sections.

## How it works

- **Live view, no snapshots.** The camera watches for the view to settle on a new page, then answers.
  Move to the next question and it answers that one. Pause it while you read, or tap **Solve now**.
- **Portrait or landscape.** Turn the phone sideways to fit a laptop screen: the camera sits on the left
  and the answer on the right. It follows the phone's sensor even with rotation lock on, and turning
  the phone doesn't restart the camera or interrupt an answer.
- **Reads the page first.** Google's on-device text recognizer (bundled, nothing is sent anywhere) reads
  the page in any orientation, and Gemma answers from that exact text. Every answer choice Gemma lists is
  checked against the page; any that aren't there are flagged instead of shown as real.
- **On-device.** Gemma 4 E4B (or the faster E2B) runs in the app with Google's LiteRT-LM, on the GPU
  when it can. No key, no daily limit, and frames never leave the phone.
- **2025 tax sheet.** Gemma's knowledge stops in January 2025, but the current EA exam tests law
  through December 31, 2025, including the One Big Beautiful Bill Act. Every question is sent with the
  matching part of [`tax2025.txt`](app/src/main/assets/tax2025.txt): 2025 rates and standard deduction,
  the senior, tips, overtime and car-loan deductions, the SALT cap, the $2,200 child tax credit, bonus
  depreciation and section 179, and penalty amounts. Sources: IRS Publication 17 (2025),
  Rev. Proc. 2024-40, Rev. Proc. 2025-32, Publication 946 (2025).
- **Solve first, then match.** When every choice is an amount, Gemma works the question out with the
  choices hidden (exam distractors are built from common mistakes, so not seeing them helps), and the app
  matches the figure to a choice itself. A match is shown on the card; no match means the math or a fact
  was probably misread, so Gemma then chooses with the choices visible and the card marks it as unsure.
- **One answer, from the page.** When the page's choices are read, Gemma's output is constrained (LiteRT-LM
  regex decoding) so ANSWER can only be one of those letters: it can't name several or make one up. It
  weighs each choice before answering. If a reply still names several (unconstrained fallback), it's asked
  once more, and a card that still has no single answer says so.
- **Stays loaded.** Gemma loads when the app opens and stays loaded while you study and for 20 minutes
  after you leave (a notification with a Stop button), so it doesn't reload every time.
- **Answer with Gemini (optional).** With a free Gemini key, Settings can switch the answering itself to
  Gemini for more reliable answers; Gemma stays available offline.
- **Double-check (optional).** Add a free Gemini API key in Settings. Tap **Double-check with Gemini**
  and the same photo goes to Gemini for a second opinion; the card shows whether it agrees. You can
  also have it double-check automatically whenever Gemma reports low confidence. On Google's free tier,
  what you send may be reviewed by people at Google, so keep it to study material.
- **Let me answer first.** A setting that hides the answer until you tap a choice.
- **History.** The last 200 questions, text only.

## Install

Download the APK from [Releases](../../releases) (or the latest build's artifact under Actions) and
open it on the phone. The first time, the app downloads Gemma 4 (about 3.7 GB for E4B; Wi-Fi recommended).
If you already have `gemma-4-E4B-it.litertlm` from Daily Facts, use **Choose file** to copy it in instead.

## Accuracy

Phone-sized models make mistakes, especially on multi-step tax calculations. Treat a low-confidence
answer, or one Gemini disagrees with, as a prompt to check your course's explanation.

## Build

`./gradlew assembleDebug` with JDK 17 and the Android SDK (platform 36). Every push builds an APK in
GitHub Actions; changing `version.txt` publishes a release.
