const PATHS = {
  notes: "M6 3.5h9l3.5 3.5v13.5H6zM9 11h6M9 15h6",
  review: "M8 7.5h11.5V20H8zM16 7.5V4H4.5v12.5H8",
  you: "M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4.5 20.5c.8-3.6 3.8-5.5 7.5-5.5s6.7 1.9 7.5 5.5",
  mic: "M12 14.500a3 3 0 0 0 3-3v-5a3 3 0 0 0-6 0v5a3 3 0 0 0 3 3zM5.5 11.500a6.5 6.5 0 0 0 13 0M12 18v3",
  upload: "M12 15.500v-11M7.5 8.500l4.5-4.5 4.5 4.500M4.5 15v5h15v-5",
  text: "M4.5 6h15M4.5 12h15M4.5 18h9",
  back: "M14.5 5l-7 7 7 7",
  more: "M5.5 12h.01M12 12h.01M18.5 12h.01",
  share: "M12 14.500v-11M8 7l4-4 4 4M7 11H5v9.500h14V11h-2",
  check: "M5 12.500l4.5 4.500L19 7",
  close: "M6 6l12 12M18 6L6 18",
};

export function Icon({ name }: { name: keyof typeof PATHS }) {
  return (
    <svg className="icon" viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" strokeWidth={name === "more" ? 3 : 1.75} strokeLinecap="round" strokeLinejoin="round" aria-hidden>
      <path d={PATHS[name]} />
    </svg>
  );
}
