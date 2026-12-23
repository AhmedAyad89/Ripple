# Rules that must hold

Read this before changing data, the AI calls, the coach or anything the user sees. The reasons are in the
[concept](https://claude.ai/artifact/FtvHvjjh29NmXAyaHcj7Xk) and the [technical
design](https://claude.ai/artifact/YX3ME12RiXtaiwVNjbK3hF).

- **The raw record is never rewritten.** A correction is a new row. What the AI read and the computed days
  can always be rebuilt from it. The one exception is what came through Health Connect: it is replaced or dropped when
  Health Connect corrects or deletes it, or when another record takes its place.
- **Never lose an entry.** It is saved before anything touches the network. Every schema change
  has a tested migration; never use a destructive one.
- **A day runs from 02:00 to 02:00**, by the entry's time in effect and its offset: use `RippleDay`, never a bare date.
  A night belongs to the morning it ends on. A day with nothing logged is a gap, never a fine day;
  only its sleep can still have a level, from the night the watch recorded.
- **The user's hand beats a guess**, also one made later from newer words, and the two look different: solid is the
  user's, dashed is the app's.
- **AI reads an entry when it is saved or corrected in words, and tags a food added by tap; code builds the days.**
  The day build makes no AI call, and neither does Overview.
- **The coach changes nothing in the record.** It writes only its notebook, trials and messages, and can pass
  on the user's own words as a new entry. Its queries run on a copy.
- **Calm rules.** No warning, score or flag when food is logged. Tags stay off Today and
  the check sheet, where they would read as one. Neutral words: never "trigger", "suspect" or
  "culprit". No red. Never ask "any symptoms?". At most one notification a week.
- **Safety.** Never suggest self-testing a food that has caused hives, swelling or breathing trouble.
- The Claude API is the only place data may be sent, and only the `claude` package opens a connection. The one exception:
  dictation goes through the phone's speech service, which may use the internet. An export and the weekly backup are
  files in a place the user chose; Ripple sends them nowhere.
- The coach searches the web through the Claude API, and its instructions say to put nothing personal in a search.
