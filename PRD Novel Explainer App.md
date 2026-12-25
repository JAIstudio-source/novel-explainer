# PRD: Novel Explainer App

Version 1 draft · 24 December 2026 · Owner: Jai Saini

## Overview

A personal Android app that reads a whole novel first, then explains it page by page in English with a natural voice, highlighting the paragraphs being explained.

**Goals**

- Explanations that follow the storyline.
- Listening starts soon after preparation, with no waiting for the whole book.
- Prepared pages work offline.
- Stay within free usage limits.

**Not in version 1:** video, accounts, a server of our own, sharing, other languages, iOS.

## User flow

1. Import a book.
2. The app extracts the text and builds a story bible (characters, relationships, timeline, chapter summaries).
3. The app prepares the first 3 pages.
4. The user reads and listens while later pages are prepared in the background.

## Requirements

### Import

- EPUB first, then text PDF, then scanned PDF with on-device OCR.
- Split the text into numbered paragraphs and remove headers, page numbers and broken lines.
- EPUB has no fixed pages, so an app page is about 300 words, ending at a paragraph break.

### Analysis and explanation

- Analyse the whole book once. Split long books into parts.
- Explain 10 pages per request (3 for the first).
- Each request carries the story bible facts up to that point, the previous batch summary and the numbered paragraphs.
- Output is JSON: `[{"paragraphs": [4, 5], "explanation": "..."}]`.
- No spoilers: never reveal anything beyond the reader’s position.
- Check that every paragraph number is valid and none is skipped.

### Voice

- One audio file per explanation item.
- Stay 3 to 5 pages ahead. Request the next batch when about 4 explained pages remain.
- A jump moves that page to the front of the queue.
- “Download whole book” prepares everything for offline use.
- The voice engine must be swappable.

### Reader

- Clean full-screen text with the current paragraphs softly highlighted.
- Collapsible explanation panel and a slim player bar (previous, play/pause, next, speed).
- Gentle auto-scroll, with a “Back to voice” button after manual scrolling.
- Tap a paragraph to play its explanation.
- Light, sepia and dark themes; font size and line spacing.
- “Original page” view for PDFs.
- Playback continues with the screen off.

## Technical design

| Area | Choice |
| --- | --- |
| App | Kotlin, Jetpack Compose |
| Storage | Room for text and progress; app files for audio |
| Background work | WorkManager, resumable queue |
| Playback | Media3 media playback service |
| Explanation AI | Gemini Flash-Lite with own API key |
| Voice | Chirp 3: HD or Kokoro (to be tested) |

**Main data:** Book, Paragraph, StoryBible, Segment (paragraph numbers, explanation, audio path, status), ReadingPosition.

## Limits and errors

- Gemini free limits are reported at about 500 requests a day and 250,000 tokens a minute for Flash-Lite. Confirm in AI Studio.
- On a 429 error, wait for the retry time, then try again.
- Chirp 3: HD includes 1 million free characters a month and needs billing enabled. Stop at 900,000.
- Save every result immediately and never generate it twice.
- Encrypt API keys with Android Keystore. Never commit them to GitHub.
- Free-tier Gemini prompts may be used by Google to improve its products.

## Success criteria

- Highlight always matches the audio being played.
- No gaps during normal sequential listening on a working connection.
- Prepared pages play fully in airplane mode.
- A 300-page book stays within the daily and monthly limits.
- Closing the app mid-preparation loses no finished work.

## Milestones

1. EPUB import and numbered paragraphs.
2. Story bible and paragraph-linked explanations.
3. Reader with highlighting.
4. Voice, background generation and offline saving.
5. PDF and scanned pages.

## Open questions

- App name.
- Chirp 3: HD or Kokoro, after a listening test.
- How detailed each page’s explanation should be (starting point: about 150 words).
