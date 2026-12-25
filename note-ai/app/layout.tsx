import type { Metadata, Viewport } from "next";
import { Schibsted_Grotesk, Source_Serif_4 } from "next/font/google";
import "./globals.css";

const ui = Schibsted_Grotesk({ subsets: ["latin", "latin-ext"], variable: "--font-ui" });
const reading = Source_Serif_4({ subsets: ["latin", "latin-ext"], variable: "--font-reading" });

export const metadata: Metadata = {
  title: { default: "Sidenote", template: "%s · Sidenote" },
  description: "Record a lecture or meeting and get a transcript, clean notes, flashcards and a quiz.",
  manifest: "/manifest.webmanifest",
  icons: { icon: "/icon.svg", apple: "/icon-192.png" },
};

export const viewport: Viewport = {
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#f3f5f8" },
    { media: "(prefers-color-scheme: dark)", color: "#11161d" },
  ],
};

export default function Layout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" className={`${ui.variable} ${reading.variable}`}>
      <body>{children}</body>
    </html>
  );
}
