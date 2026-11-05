import type { SVGProps } from "react";
type Props = SVGProps<SVGSVGElement>;
const defaults: Props = {
  viewBox: "0 0 24 24",
  width: 24,
  height: 24,
  fill: "none",
  stroke: "currentColor",
  strokeWidth: 1.5,
  strokeLinecap: "round",
  strokeLinejoin: "round",
  "aria-hidden": true,
  focusable: false,
};
/** Original line backpack: shoulder straps, handle and zipped front pocket. */
export function BagIcon(props: Props) {
  return (
    <svg {...defaults} {...props}>
      <path d="M9 6V4a3 3 0 0 1 6 0v2M7 8H5v11M17 8h2v11M8 6h8a3 3 0 0 1 3 3v11H5V9a3 3 0 0 1 3-3Z" />
      <rect x="8" y="12" width="8" height="6" rx="1" />
      <path d="M8 14h8m-2 0v2" />
    </svg>
  );
}
/** Original eight-tooth gear. */
export function GearIcon(props: Props) {
  return (
    <svg {...defaults} {...props}>
      <path
        d="m10 2 4 0 .6 3 1.4.6 2.5-1.7 2.8 2.8-1.7 2.5.6 1.4 3 .6v4l-3 .6-.6 1.4 1.7 2.5-2.8 2.8-2.5-1.7-1.4.6-.6 3h-4l-.6-3-1.4-.6-2.5 1.7-2.8-2.8 1.7-2.5-.6-1.4-3-.6v-4l3-.6.6-1.4-1.7-2.5 2.8-2.8L8 5.6 9.4 5Z"
        transform="translate(1 1) scale(.9)"
      />
      <circle cx="12" cy="12" r="3" />
    </svg>
  );
}
export function CloseIcon(props: Props) {
  return (
    <svg {...defaults} {...props}>
      <path d="m6 6 12 12M18 6 6 18" />
    </svg>
  );
}

/** Line icons use the same viewbox, stroke and size as the shell controls. */
export function SmileIcon(props: Props) {
  return <svg {...defaults} {...props}><circle cx="12" cy="12" r="9" /><path d="M7 14q5 6 10 0M8 8v2M16 8v2" /></svg>;
}
export function SpeechIcon(props: Props) {
  return <svg {...defaults} {...props}><path d="M3 4h18v13H9l-6 4ZM7 9h10M7 13h6" /></svg>;
}
