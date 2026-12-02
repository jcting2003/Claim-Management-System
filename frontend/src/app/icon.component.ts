import { Component, Input } from "@angular/core";
const paths: Record<string, string> = {
  bell: "M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9 M10 21h4",
  shield: "M12 3 20 6v6c0 5-8 9-8 9s-8-4-8-9V6z M8 12l3 3 5-6",
  grid: "M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z",
  claims: "M6 3h9l4 4v14H6z M14 3v5h5 M9 12h7 M9 16h5",
  policy: "M12 3 20 6v6c0 5-8 9-8 9s-8-4-8-9V6z",
  team: "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2 M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8 M17 4a4 4 0 0 1 0 8 M22 21v-2a4 4 0 0 0-3-3.8",
  chart: "M4 3v18h17 M8 16v-4 M13 16V8 M18 16V5",
  search: "M21 21l-5-5 M18 10a8 8 0 1 1-16 0 8 8 0 0 1 16 0",
  arrow: "M5 12h14 M14 7l5 5-5 5",
  down: "m7 10 5 5 5-5",
  right: "m9 5 7 7-7 7",
  left: "m15 5-7 7 7 7",
  plus: "M12 5v14 M5 12h14",
  close: "m6 6 12 12 M6 18 18 6",
  refresh:
    "M20 7v5h-5 M4 17v-5h5 M6 7a7 7 0 0 1 12-2l2 3 M4 16l2 3a7 7 0 0 0 12-2",
  car: "m5 6-2 7v6h3v-3h12v3h3v-6l-2-7z M3 12h18 M7 14h1 M16 14h1",
  home: "m3 11 9-8 9 8 M5 10v11h14V10 M9 21v-7h6v7",
  clock: "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M12 7v5l3 2",
  message: "M21 4H3v14h5l4 4v-4h9z M7 8h10 M7 12h7",
  check: "m5 12 4 4L19 6",
  upload: "M12 16V3 M7 8l5-5 5 5 M4 16v5h16v-5",
  file: "M6 3h8l4 4v14H6z M14 3v5h4",
  filter: "M4 7h16 M7 12h10 M10 17h4",
  help: "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0 M9.5 9a2.5 2.5 0 0 1 5 0c0 2-2.5 2-2.5 4 M12 17h.01",
  logout: "M9 4H4v16h5 M10 12h11 M17 8l4 4-4 4",
  briefcase: "M3 7h18v14H3z M8 7V3h8v4 M3 12h18 M10 12v3h4v-3",
  lock: "M5 10h14v11H5z M8 10V6a4 4 0 0 1 8 0v4",
  mail: "M3 5h18v14H3z m0 0 9 8 9-8",
  calendar: "M4 5h16v16H4z M4 10h16 M8 3v4 M16 3v4",
  menu: "M4 6h16 M4 12h16 M4 18h16",
};
@Component({
  selector: "ui-icon",
  standalone: true,
  template:
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.65" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path [attr.d]="path"/></svg>',
  styles: [
    ":host{display:inline-flex;width:20px;height:20px;flex-shrink:0}svg{width:100%;height:100%}",
  ],
})
export class IconComponent {
  @Input() name = "claims";
  get path() {
    return paths[this.name] || paths["claims"];
  }
}
