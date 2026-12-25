export type Segment = { start: number | null; speaker: string | null; text: string };
export type Style = "outline" | "detailed" | "cornell" | "simple";
export type Status = "uploading" | "processing" | "ready" | "failed";
export type Source = "recording" | "audio" | "video" | "text";

export type Flashcard = { front: string; back: string };
export type QuizQuestion = { question: string; options: string[]; answer: number; explanation: string };
export type Translation = { language: string; target: "notes" | "transcript"; text: string };

export type NoteListItem = {
  id: string;
  title: string;
  source: Source;
  status: Status;
  stage: string | null;
  summary: string | null;
  duration: number | null;
  created_at: string;
};

export type Note = NoteListItem & {
  error: string | null;
  language: string | null;
  transcript: Segment[] | null;
  body: string | null;
  action_items: string[] | null;
  style: Style;
  share_token: string | null;
  has_media: boolean;
  flashcards: Flashcard[] | null;
  quiz: QuizQuestion[] | null;
  translations: Translation[];
};

export const STYLES: { id: Style; label: string; hint: string }[] = [
  { id: "outline", label: "Outline", hint: "Headings and tight bullet points" },
  { id: "detailed", label: "Detailed", hint: "Full explanations and examples" },
  { id: "cornell", label: "Cornell", hint: "Cue questions beside the notes" },
  { id: "simple", label: "Plain and simple", hint: "Everyday words, explained from scratch" },
];

export const LANGUAGES = [
  "Afrikaans", "Albanian", "Amharic", "Arabic", "Armenian", "Azerbaijani", "Basque", "Bengali", "Bosnian",
  "Bulgarian", "Burmese", "Catalan", "Chinese (Simplified)", "Chinese (Traditional)", "Croatian", "Czech",
  "Danish", "Dutch", "English", "Estonian", "Filipino", "Finnish", "French", "Galician", "Georgian", "German",
  "Greek", "Gujarati", "Hebrew", "Hindi", "Hungarian", "Icelandic", "Indonesian", "Irish", "Italian", "Japanese",
  "Kannada", "Kazakh", "Khmer", "Korean", "Latvian", "Lithuanian", "Macedonian", "Malay", "Malayalam", "Marathi",
  "Mongolian", "Nepali", "Norwegian", "Persian", "Polish", "Portuguese", "Punjabi", "Romanian", "Russian",
  "Serbian", "Slovak", "Slovenian", "Spanish", "Swahili", "Swedish", "Tamil", "Telugu", "Thai", "Turkish",
  "Ukrainian", "Urdu", "Uzbek", "Vietnamese", "Welsh", "Zulu",
] as const;
