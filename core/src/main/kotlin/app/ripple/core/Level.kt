package app.ripple.core

/** How a day felt on one [Axis]. A day nobody rated has no level, which is not the same as [Fine]. */
enum class Level { Fine, Meh, Bad }

/** What a level is about. */
enum class Axis { Overall, Gut, Sleep, Energy }
