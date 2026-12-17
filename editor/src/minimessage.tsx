import type { CSSProperties, ReactNode } from 'react';

const NAMED: Record<string, string> = {
  black: '#000000', dark_blue: '#0000aa', dark_green: '#00aa00', dark_aqua: '#00aaaa',
  dark_red: '#aa0000', dark_purple: '#aa00aa', gold: '#ffaa00', gray: '#aaaaaa',
  dark_gray: '#555555', blue: '#5555ff', green: '#55ff55', aqua: '#55ffff',
  red: '#ff5555', light_purple: '#ff55ff', yellow: '#ffff55', white: '#ffffff',
};

/**
 * Tiny MiniMessage renderer for the preview: named colors, <color:#hex>,
 * bold, italic, underline, strikethrough. Everything else is stripped.
 * The real client renders the full format; this is an approximation.
 */
export function renderMiniMessage(input: string): ReactNode {
  const parts: ReactNode[] = [];
  const stack: CSSProperties[] = [{}];
  const token = /<(\/?)([a-z_]+(?::#[0-9a-fA-F]{6})?)>|([^<]+)/g;
  let match: RegExpExecArray | null;
  let key = 0;
  while ((match = token.exec(input)) !== null) {
    const [, closing, tag, text] = match;
    if (text !== undefined) {
      parts.push(
        <span key={key++} style={stack[stack.length - 1]}>
          {text.replace('{player}', 'Steve')}
        </span>,
      );
      continue;
    }
    if (closing) {
      if (stack.length > 1) stack.pop();
      continue;
    }
    const style: CSSProperties = { ...stack[stack.length - 1] };
    if (NAMED[tag]) style.color = NAMED[tag];
    else if (tag.startsWith('color:#')) style.color = tag.slice(6);
    else if (tag === 'bold' || tag === 'b') style.fontWeight = 'bold';
    else if (tag === 'italic' || tag === 'i') style.fontStyle = 'italic';
    else if (tag === 'underlined' || tag === 'u') style.textDecoration = 'underline';
    else if (tag === 'strikethrough' || tag === 'st') style.textDecoration = 'line-through';
    else continue;
    stack.push(style);
  }
  return parts;
}
