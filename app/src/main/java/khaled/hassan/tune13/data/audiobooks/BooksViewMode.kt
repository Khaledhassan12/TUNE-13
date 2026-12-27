package khaled.hassan.tune13.data.audiobooks

/**
 * Which way the books catalogue opens, and what the one button in its top bar
 * does to it.
 *
 * The catalogue used to open on rows, so the page a listener came back to was a
 * list of titles, while the thing a book is recognised by is its cover. It
 * opens on covers now. The answer lives here as one constant so the first frame
 * and the fallback for a phone that has never been asked cannot disagree.
 *
 * Kept apart from [AudiobookViewMode], which owns the Context and the file,
 * because this is the decision itself - and a decision is worth a check that
 * does not need a phone.
 */
const val BOOKS_OPEN_AS_GRID = true

/**
 * The view the page should draw: the choice [stored] on the phone, or the
 * default when nobody has chosen yet.
 *
 * A stored `false` is a listener who asked for rows, and rows are what he keeps
 * across a restart; only a phone that has never answered falls back.
 */
fun booksGrid(stored: Boolean?): Boolean = stored ?: BOOKS_OPEN_AS_GRID

/** The other view: the top bar's one button, both ways. */
fun booksGridFlipped(grid: Boolean): Boolean = !grid
