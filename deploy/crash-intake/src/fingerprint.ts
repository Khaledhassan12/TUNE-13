/**
 * The cause a report belongs to, taken from the stack alone.
 *
 * Grouping is only useful if the same bug lands in the same group every time,
 * and a raw stack cannot do that: line numbers move with every release, and the
 * frames below ours belong to Android and change with the version. So a cause
 * is the exception's own name plus the first few frames of our own code, with
 * everything that moves between builds stripped out.
 *
 * The result is readable on purpose. A hash would be shorter, but a group that
 * says `IllegalStateException|khaled.hassan.tune13.ui.MainViewModel.load` can be
 * read in a list without opening it, which is the whole point of a grouped view.
 */
/**
 * The name a cause is known by, from the report's first line.
 *
 * For a crash that is the exception's own name, and the message after it goes:
 * it can quote a title or a search, and two reports of one bug rarely share it.
 *
 * A report Android recorded for us is different. Its first line is our own
 * words, `app stopped: <why>`, and the why is the whole of what happened: a
 * process the system killed for room, one that died on a native signal, and one
 * that stopped answering are three different faults. Taking the text before the
 * first colon called all three `app stopped` and counted them as one cause,
 * which is how fifty native crashes and seventeen evictions came out of the
 * grouped read as a single row. The words after the colon are ours, so they are
 * safe to keep.
 */
function nameOf(head: string): string {
  const stop = /^app stopped:\s*(.+)$/.exec(head.trim());
  if (stop) return `app stopped: ${stop[1].trim()}`;
  return head.split(":")[0].trim();
}

export function fingerprint(kind: string, stack: string): string {
  const lines = stack.split("\n");
  const head = lines.find((line) => line.trim().length > 0) ?? "";
  // "java.lang.IllegalStateException: message" - the message goes: it can quote
  // a title, a search or an address, and two reports of one bug rarely share it.
  const exception = nameOf(head).slice(0, 120) || "unknown";

  const frames = lines
    .filter((line) => /^\s+at\s/.test(line))
    .map((line) => line.trim().replace(/^at\s+/, "").replace(/\(.*\)\s*$/, ""))
    .filter((frame) => frame.includes("khaled.hassan.tune13"))
    .slice(0, 3);

  return [kind, exception, ...frames].join("|").slice(0, 400);
}
