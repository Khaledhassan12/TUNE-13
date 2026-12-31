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
export function fingerprint(kind: string, stack: string): string {
  const lines = stack.split("\n");
  const head = lines.find((line) => line.trim().length > 0) ?? "";
  // "java.lang.IllegalStateException: message" - the message goes: it can quote
  // a title, a search or an address, and two reports of one bug rarely share it.
  const exception = head.split(":")[0].trim().slice(0, 120) || "unknown";

  const frames = lines
    .filter((line) => /^\s+at\s/.test(line))
    .map((line) => line.trim().replace(/^at\s+/, "").replace(/\(.*\)\s*$/, ""))
    .filter((frame) => frame.includes("khaled.hassan.tune13"))
    .slice(0, 3);

  return [kind, exception, ...frames].join("|").slice(0, 400);
}
