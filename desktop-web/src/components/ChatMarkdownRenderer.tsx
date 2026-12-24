import React, { useMemo } from 'react';

type MarkdownBlock =
  | { type: 'heading'; level: number; text: string }
  | { type: 'code'; language: string; code: string }
  | { type: 'table'; headers: string[]; rows: string[][] }
  | { type: 'ul'; items: string[] }
  | { type: 'ol'; items: string[] }
  | { type: 'hr' }
  | { type: 'paragraph'; text: string };

const SEPARATOR_ROW_RE = /^\s*\|?(\s*:?-{2,}:?\s*\|)+\s*:?-{2,}:?\s*\|?\s*$/;
const SINGLE_COL_SEP_RE = /^\s*\|?\s*:?-{2,}:?\s*\|?\s*$/;
const HEADING_RE = /^(#{1,6})\s+(.*)$/;
const BULLET_RE = /^\s*[-*•]\s+(.*)$/;
const NUMBERED_RE = /^\s*(\d+)[.)]\s+(.*)$/;
const HR_RE = /^\s*([-*_])\s*\1\s*\1[\s\-*_]*$/;

function isTableSeparatorLine(line: string): boolean {
  if (!line.includes('-')) return false;
  return SEPARATOR_ROW_RE.test(line) || (line.includes('|') && SINGLE_COL_SEP_RE.test(line));
}

function splitTableRow(line: string): string[] {
  let trimmed = line.trim();
  if (trimmed.startsWith('|')) trimmed = trimmed.slice(1);
  if (trimmed.endsWith('|')) trimmed = trimmed.slice(0, -1);
  return trimmed.split('|').map((cell) => cell.trim());
}

/**
 * Lightweight, streaming-safe Markdown block parser for GVPL Dost & Screen Copilot.
 * Handles unclosed code fences, tables, headings, bullet/numbered lists, HRs, and paragraphs.
 */
export function parseChatMarkdownBlocks(raw: string): MarkdownBlock[] {
  const text = (raw || '').replace(/\r\n/g, '\n');
  if (!text.trim()) return [];

  const lines = text.split('\n');
  const blocks: MarkdownBlock[] = [];
  let i = 0;

  while (i < lines.length) {
    const rawLine = lines[i];
    const trimmed = rawLine.trim();

    if (!trimmed) {
      i += 1;
      continue;
    }

    // Fenced code block (safe even when unclosed during streaming)
    if (trimmed.startsWith('```')) {
      const language = trimmed.slice(3).trim();
      const codeLines: string[] = [];
      i += 1;
      while (i < lines.length && !lines[i].trim().startsWith('```')) {
        codeLines.push(lines[i]);
        i += 1;
      }
      if (i < lines.length && lines[i].trim().startsWith('```')) {
        i += 1;
      }
      blocks.push({ type: 'code', language, code: codeLines.join('\n') });
      continue;
    }

    // Horizontal rule
    if (HR_RE.test(trimmed)) {
      blocks.push({ type: 'hr' });
      i += 1;
      continue;
    }

    // Heading (# .. ######)
    const headingMatch = trimmed.match(HEADING_RE);
    if (headingMatch) {
      blocks.push({
        type: 'heading',
        level: Math.min(6, headingMatch[1].length),
        text: headingMatch[2].trim(),
      });
      i += 1;
      continue;
    }

    // Markdown table
    if (
      trimmed.includes('|') &&
      i + 1 < lines.length &&
      isTableSeparatorLine(lines[i + 1])
    ) {
      const headers = splitTableRow(rawLine);
      i += 2; // skip header + separator
      const rows: string[][] = [];
      while (i < lines.length) {
        const rowLine = lines[i].trim();
        if (!rowLine || !rowLine.includes('|')) break;
        const cells = splitTableRow(lines[i]);
        // Normalize column count to headers length
        while (cells.length < headers.length) cells.push('');
        rows.push(cells.slice(0, Math.max(headers.length, cells.length)));
        i += 1;
      }
      if (headers.length > 0) {
        blocks.push({ type: 'table', headers, rows });
        continue;
      }
    }

    // Bullet list
    if (BULLET_RE.test(rawLine)) {
      const items: string[] = [];
      while (i < lines.length) {
        const m = lines[i].match(BULLET_RE);
        if (!m) break;
        items.push(m[1].trim());
        i += 1;
      }
      blocks.push({ type: 'ul', items });
      continue;
    }

    // Numbered list
    if (NUMBERED_RE.test(rawLine)) {
      const items: string[] = [];
      while (i < lines.length) {
        const m = lines[i].match(NUMBERED_RE);
        if (!m) break;
        items.push(m[2].trim());
        i += 1;
      }
      blocks.push({ type: 'ol', items });
      continue;
    }

    // Paragraph (combine consecutive plain text lines)
    const paraLines: string[] = [];
    while (i < lines.length) {
      const candidate = lines[i];
      const cTrim = candidate.trim();
      if (
        !cTrim ||
        cTrim.startsWith('```') ||
        HR_RE.test(cTrim) ||
        HEADING_RE.test(cTrim) ||
        BULLET_RE.test(candidate) ||
        NUMBERED_RE.test(candidate) ||
        (cTrim.includes('|') && i + 1 < lines.length && isTableSeparatorLine(lines[i + 1]))
      ) {
        break;
      }
      paraLines.push(candidate.trim());
      i += 1;
    }
    if (paraLines.length > 0) {
      blocks.push({ type: 'paragraph', text: paraLines.join('\n') });
    } else {
      i += 1;
    }
  }

  return blocks;
}

/**
 * Renders inline Markdown safely: **bold**, *italic*, `code`, and graceful handling of partial streaming tokens.
 */
function renderInlineMarkdown(input: string, keyPrefix: string): React.ReactNode[] {
  const nodes: React.ReactNode[] = [];
  let i = 0;
  let tokenIdx = 0;
  let plainBuf = '';

  const flushPlain = () => {
    if (plainBuf) {
      nodes.push(<React.Fragment key={`${keyPrefix}_t_${tokenIdx++}`}>{plainBuf}</React.Fragment>);
      plainBuf = '';
    }
  };

  while (i < input.length) {
    // Inline code `...`
    if (input[i] === '`') {
      const end = input.indexOf('`', i + 1);
      if (end > i + 1) {
        flushPlain();
        nodes.push(
          <code
            key={`${keyPrefix}_c_${tokenIdx++}`}
            className="rounded bg-[var(--gvpl-header)] px-1 py-0.5 font-mono text-[11px] text-[var(--gvpl-text)] border border-[var(--gvpl-border)]/70"
          >
            {input.slice(i + 1, end)}
          </code>
        );
        i = end + 1;
        continue;
      }
      // Unclosed backtick while streaming: strip lone trailing marker cleanly
      if (end === -1 && i === input.length - 1) {
        i += 1;
        continue;
      }
    }

    // Bold **...** (or unclosed **... while streaming)
    if (input[i] === '*' && input[i + 1] === '*') {
      const end = input.indexOf('**', i + 2);
      if (end > i + 2) {
        flushPlain();
        const inner = input.slice(i + 2, end);
        nodes.push(
          <strong key={`${keyPrefix}_b_${tokenIdx++}`} className="font-bold text-[var(--gvpl-text)]">
            {renderInlineMarkdown(inner, `${keyPrefix}_bi_${tokenIdx}`)}
          </strong>
        );
        i = end + 2;
        continue;
      }
      if (end === -1) {
        // Streaming partial bold: render rest as bold without showing raw "**"
        flushPlain();
        const rest = input.slice(i + 2);
        if (rest) {
          nodes.push(
            <strong key={`${keyPrefix}_bs_${tokenIdx++}`} className="font-bold text-[var(--gvpl-text)]">
              {rest}
            </strong>
          );
        }
        break;
      }
    }

    // Italic *...*
    if (input[i] === '*' && input[i + 1] !== '*' && input[i + 1] !== ' ' && i + 1 < input.length) {
      const end = input.indexOf('*', i + 1);
      if (end > i + 1 && input[end - 1] !== ' ') {
        flushPlain();
        const inner = input.slice(i + 1, end);
        nodes.push(
          <em key={`${keyPrefix}_i_${tokenIdx++}`} className="italic">
            {renderInlineMarkdown(inner, `${keyPrefix}_ii_${tokenIdx}`)}
          </em>
        );
        i = end + 1;
        continue;
      }
    }

    plainBuf += input[i];
    i += 1;
  }

  flushPlain();
  return nodes;
}

export const ChatMarkdownRenderer: React.FC<{
  text: string;
  className?: string;
}> = ({ text, className = '' }) => {
  const blocks = useMemo(() => parseChatMarkdownBlocks(text), [text]);

  if (blocks.length === 0) return null;

  return (
    <div className={`space-y-2 text-xs leading-relaxed text-[var(--gvpl-text)] ${className}`}>
      {blocks.map((block, idx) => {
        if (block.type === 'heading') {
          const sizeCls =
            block.level === 1
              ? 'text-sm font-extrabold text-[var(--gvpl-text)] pt-1.5 border-b border-[var(--gvpl-border)] pb-1'
              : block.level === 2
                ? 'text-[13px] font-bold text-[var(--gvpl-accent)] pt-1 border-b border-[var(--gvpl-border)]/70 pb-0.5'
                : 'text-xs font-bold text-[var(--gvpl-text)] pt-0.5';
          return (
            <div key={idx} className={sizeCls}>
              {renderInlineMarkdown(block.text, `h_${idx}`)}
            </div>
          );
        }

        if (block.type === 'hr') {
          return <hr key={idx} className="border-[var(--gvpl-border)] my-1.5" />;
        }

        if (block.type === 'code') {
          return (
            <div
              key={idx}
              className="overflow-x-auto rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-header)]/60"
            >
              {block.language && (
                <div className="border-b border-[var(--gvpl-border)] px-2.5 py-1 text-[10px] font-mono font-semibold uppercase tracking-wide text-[var(--gvpl-text-meta)]">
                  {block.language}
                </div>
              )}
              <pre className="p-2.5 text-[11px] font-mono leading-snug text-[var(--gvpl-text)] whitespace-pre">
                <code>{block.code}</code>
              </pre>
            </div>
          );
        }

        if (block.type === 'ul') {
          return (
            <ul key={idx} className="space-y-1 pl-4 list-disc marker:text-[var(--gvpl-accent)]">
              {block.items.map((item, bIdx) => (
                <li key={bIdx} className="text-[var(--gvpl-text-sec)]">
                  {renderInlineMarkdown(item, `ul_${idx}_${bIdx}`)}
                </li>
              ))}
            </ul>
          );
        }

        if (block.type === 'ol') {
          return (
            <ol key={idx} className="space-y-1 pl-5 list-decimal marker:font-semibold marker:text-[var(--gvpl-accent)]">
              {block.items.map((item, oIdx) => (
                <li key={oIdx} className="text-[var(--gvpl-text-sec)]">
                  {renderInlineMarkdown(item, `ol_${idx}_${oIdx}`)}
                </li>
              ))}
            </ol>
          );
        }

        if (block.type === 'table') {
          return (
            <div
              key={idx}
              className="overflow-x-auto rounded-lg border border-[var(--gvpl-border)] bg-[var(--gvpl-bg)]"
            >
              <table className="w-full border-collapse text-[11px]">
                <thead>
                  <tr className="bg-[var(--gvpl-header)] border-b border-[var(--gvpl-border)]">
                    {block.headers.map((h, hIdx) => (
                      <th
                        key={hIdx}
                        className="px-2.5 py-1.5 text-left font-bold text-[var(--gvpl-text)] whitespace-nowrap"
                      >
                        {renderInlineMarkdown(h, `th_${idx}_${hIdx}`)}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {block.rows.map((row, rIdx) => (
                    <tr
                      key={rIdx}
                      className="border-b border-[var(--gvpl-border)] last:border-b-0 odd:bg-transparent even:bg-[var(--gvpl-card)]/40"
                    >
                      {row.map((cell, cIdx) => (
                        <td
                          key={cIdx}
                          className="px-2.5 py-1.5 text-[var(--gvpl-text-sec)] align-top"
                        >
                          {renderInlineMarkdown(cell || '-', `td_${idx}_${rIdx}_${cIdx}`)}
                        </td>
                      ))}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          );
        }

        const paraLines = block.text.split('\n');
        return (
          <p key={idx} className="text-[var(--gvpl-text-sec)] leading-relaxed">
            {paraLines.map((line, lIdx) => (
              <React.Fragment key={lIdx}>
                {lIdx > 0 && <br />}
                {renderInlineMarkdown(line, `p_${idx}_${lIdx}`)}
              </React.Fragment>
            ))}
          </p>
        );
      })}
    </div>
  );
};
