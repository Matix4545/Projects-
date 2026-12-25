import Markdown from "react-markdown";
import remarkGfm from "remark-gfm";

// Raw HTML in notes is ignored by react-markdown, so shared notes can't carry scripts.
export function Prose({ children, lang }: { children: string; lang?: string }) {
  return (
    <div className="prose" dir="auto" lang={lang}>
      <Markdown remarkPlugins={[remarkGfm]} disallowedElements={["img"]} components={{ table: (p) => <div className="scroll"><table>{p.children}</table></div> }}>
        {children}
      </Markdown>
    </div>
  );
}
