import type { AgentStep, JarvisAction } from '../types/jarvis';

function normalize(text: string): string {
  return text
    .toLowerCase()
    .replace(/ç/g, 'c')
    .replace(/ğ/g, 'g')
    .replace(/ı/g, 'i')
    .replace(/İ/g, 'i')
    .replace(/ö/g, 'o')
    .replace(/ş/g, 's')
    .replace(/ü/g, 'u')
    .replace(/-/g, ' ')
    .replace(/[^\p{L}\p{N}\s'"]/gu, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function stripQuotes(text: string): string {
  return text.replace(/^["'“”‘’]+|["'“”‘’]+$/g, '').trim();
}

const TORCH_ON = new Set(['fener', 'feneri ac', 'fener ac', 'flasi ac', 'flas ac', 'isigi ac']);
const TORCH_OFF = new Set([
  'feneri kapat',
  'fener kapat',
  'feneri kapa',
  'flasi kapat',
  'flas kapat',
  'isigi kapat',
]);

function matchNotesWorkflow(rawPrompt: string, norm: string): JarvisAction | null {
  const mentionsNotesPlace =
    /\b(notlar|notlara|notlari|notlarda|not defteri|not defterine|not defterinde|not yeri|not yerine|not bolumu|not bolumune)\b/.test(
      norm
    );
  if (!mentionsNotesPlace) return null;

  // Preserve screen-capture note commands
  if (norm.includes('ekran') && (norm.includes('not al') || norm.includes('kaydet'))) {
    return null;
  }

  // Search inside notes: e.g. "notlarda toplantı ara"
  const searchMatch = rawPrompt.match(
    /(?:notlarda|not\s+defterinde|notlar\s+(?:içinde|icinde))\s+(.+?)\s+(?:ara|bul)\b/i
  );
  if (searchMatch?.[1]) {
    const query = stripQuotes(searchMatch[1]);
    if (query) {
      return {
        intent: 'run_ui_workflow',
        target: 'notes_search',
        minutes: null,
        seconds: null,
        message: query,
        steps: [
          { type: 'navigate', target: 'NOTES', label: 'Notlar bölümüne giriliyor' },
          {
            type: 'type_text',
            target: 'notes-search-input',
            value: query,
            label: `Notlarda aranıyor: "${query}"`,
          },
        ],
      };
    }
  }

  // Explicit title + content: e.g. "notlara gir başlık Market içerik Süt ve ekmek yaz"
  const titleContentMatch = rawPrompt.match(
    /ba[sş]l[ıi](?:k|[gğ][ıi])?\s*[:-]?\s*(.+?)\s+(?:i[çc]eri(?:k|[gğ]i?)?|metin|metni|notu?)\s*[:-]?\s*(.+?)(?:\s+(?:diye\s+)?(?:yaz|ekle|kaydet|b[ıi]rak|olu[sş]tur))?[.!?]*$/i
  );
  if (titleContentMatch?.[1] && titleContentMatch?.[2]) {
    const title = stripQuotes(titleContentMatch[1]);
    const content = stripQuotes(titleContentMatch[2]);
    if (content) {
      const steps: AgentStep[] = [
        { type: 'navigate', target: 'NOTES', label: 'Notlar sekmesine giriliyor' },
        { type: 'click_target', target: 'notes-new-button', label: 'Yeni Not butonuna basılıyor' },
        { type: 'type_text', target: 'notes-title-input', value: title, label: `Başlık yazılıyor: "${title}"` },
        { type: 'type_text', target: 'notes-content-input', value: content, label: `Not yazılıyor: "${content}"` },
        { type: 'click_target', target: 'notes-save-button', label: 'Kaydet butonuna basılıyor' },
      ];
      return {
        intent: 'run_ui_workflow',
        target: `notes_create:${title}`,
        minutes: null,
        seconds: null,
        message: content,
        steps,
      };
    }
  }

  // Quoted content: e.g. "notlar yerine gir ve 'selam' yaz"
  const quoted = rawPrompt.match(/["“”'‘’]([^"“”'‘’]{1,220})["“”'‘’]/);
  let extractedContent = quoted?.[1]?.trim() ?? '';

  if (!extractedContent) {
    // Natural pattern: "... notlar yerine gir (ve) <content> yaz/ekle/kaydet/bırak"
    const cleaned = rawPrompt
      .trim()
      .replace(/^(?:hey\s+)?jarvis[\s,:]+/i, '')
      .trim();

    const afterEnterMatch = cleaned.match(
      /(?:notlar(?:a|da)?(?:\s+(?:yerine|b[öo]l[üu]m[üu]ne|k[ıi]sm[ıi]na|sayfas[ıi]na))?|not\s+defteri(?:ne|nde)?)(?:\s+(?:gir|girip|a[çc]|a[çc][ıi]p|ge[çc]|ge[çc]ip))(?:\s+(?:ve|de|sonra|ard[ıi]ndan|oraya|buraya))*[\s,:-]+(.+?)(?:\s+(?:diye|olarak))?\s+(?:yaz|yazs[ıi]n|ekle|kaydet|b[ıi]rak|olu[sş]tur|not\s+al)(?:\s+(?:l[üu]tfen|hemen))?[.!?]*$/i
    );

    if (afterEnterMatch?.[1]) {
      extractedContent = stripQuotes(afterEnterMatch[1]);
    } else {
      const directWriteMatch = cleaned.match(
        /(?:notlar(?:a)?|not\s+defteri(?:ne)?)(?:\s+(?:[şs]unu|[şs]öyle|yeni\s+not\s+olarak))?\s+(.+?)(?:\s+(?:diye|olarak))?\s+(?:yaz|yazs[ıi]n|ekle|kaydet|b[ıi]rak|olu[sş]tur)(?:\s+(?:l[üu]tfen|hemen))?[.!?]*$/i
      );
      if (directWriteMatch?.[1]) {
        extractedContent = stripQuotes(directWriteMatch[1]);
      }
    }
  }

  // Filter out empty or filler-only extractions like "yeni not" / "bir not"
  const normContent = normalize(extractedContent);
  if (
    extractedContent &&
    normContent &&
    !new Set(['yeni not', 'bir not', 'not', 'bunu', 'sunu']).has(normContent)
  ) {
    const steps: AgentStep[] = [
      { type: 'navigate', target: 'NOTES', label: 'Notlar sekmesine giriliyor' },
      { type: 'click_target', target: 'notes-new-button', label: 'Yeni Not butonuna basılıyor' },
      {
        type: 'type_text',
        target: 'notes-content-input',
        value: extractedContent,
        label: `Not yazılıyor: "${extractedContent}"`,
      },
      { type: 'click_target', target: 'notes-save-button', label: 'Kaydet butonuna basılıyor' },
    ];
    return {
      intent: 'run_ui_workflow',
      target: 'notes_create',
      minutes: null,
      seconds: null,
      message: extractedContent,
      steps,
    };
  }

  // Only opening/entering notes
  if (/\b(gir|girip|ac|gec|git|bak)\b/.test(norm)) {
    return {
      intent: 'run_ui_workflow',
      target: 'navigate_notes',
      minutes: null,
      seconds: null,
      message: '',
      steps: [{ type: 'navigate', target: 'NOTES', label: 'Notlar sekmesine giriliyor' }],
    };
  }

  return null;
}

function matchSettingsAndNavigationWorkflow(rawPrompt: string, norm: string): JarvisAction | null {
  const mentionsSettings = /\b(ayarlar|ayarlara|ayarlar yerine|ayarlardan|ayar bolumu)\b/.test(norm);

  if (mentionsSettings) {
    // Update user context inside Settings
    const ctxMatch = rawPrompt.match(
      /(?:ba[ğg]lam(?:a|ına|ina)?|kullan[ıi]c[ıi]\s+ba[ğg]lam(?:a|ına|ina)?)\s*(?:olarak|şunu|sunu|[:-])?\s+(.+?)(?:\s+(?:diye|olarak))?\s+(?:yaz|ekle|kaydet)[.!?]*$/i
    );
    if (ctxMatch?.[1]) {
      const ctxValue = stripQuotes(ctxMatch[1]);
      if (ctxValue) {
        return {
          intent: 'run_ui_workflow',
          target: 'settings_update_context',
          minutes: null,
          seconds: null,
          message: ctxValue,
          steps: [
            { type: 'navigate', target: 'SETTINGS', label: 'Ayarlar sekmesine giriliyor' },
            {
              type: 'type_text',
              target: 'setting-user-context-input',
              value: ctxValue,
              label: 'Kullanıcı bağlamı yazılıyor',
            },
            {
              type: 'click_target',
              target: 'setting-save-context-button',
              label: 'Bağlamı Kaydet butonuna basılıyor',
            },
          ],
        };
      }
    }

    // Specific setting toggle inside Settings
    const toggleTargets: Array<{ match: RegExp; targetId: string; label: string }> = [
      {
        match: /\b(gorunur|ekranda|normal kullan|on plan|ajan)\b/,
        targetId: 'setting-visible-agent-mode',
        label: 'Görünür kullanım modu değiştiriliyor',
      },
      {
        match: /\b(koyu tema\w*|karanlik\w*|obsidian|tema\w*)\b/,
        targetId: 'setting-dark-theme',
        label: 'Tema ayarı değiştiriliyor',
      },
      {
        match: /\b(kayan baloncuk\w*|baloncug\w*|baloncuk\w*)\b/,
        targetId: 'setting-floating-bubble',
        label: 'Kayan baloncuk ayarı değiştiriliyor',
      },
      {
        match: /\b(sesli uyan\w*|uyandirma\w*|wake\w*)\b/,
        targetId: 'setting-wake-word',
        label: 'Sesli uyandırma ayarı değiştiriliyor',
      },
      {
        match: /\b(sesli oku\w*|tts|yanitlari oku\w*)\b/,
        targetId: 'setting-speak-replies',
        label: 'Sesli okuma (TTS) ayarı değiştiriliyor',
      },
      {
        match: /\b(el hareket\w*|kamera kontrol\w*)\b/,
        targetId: 'setting-news-air-gesture',
        label: 'El hareketi ayarı değiştiriliyor',
      },
      {
        match: /\b(proaktif\w*|whatsapp\w*)\b/,
        targetId: 'setting-proactive-alerts',
        label: 'Proaktif WhatsApp ayarı değiştiriliyor',
      },
      {
        match: /\b(otomatik calistir\w*|oto aksiyon\w*)\b/,
        targetId: 'setting-auto-execute',
        label: 'Otomatik çalıştırma ayarı değiştiriliyor',
      },
    ];

    const hasToggleVerb = /\b(ac|kapat|kapa|degistir|aktif et|devre disi)\b/.test(norm);
    if (hasToggleVerb) {
      for (const item of toggleTargets) {
        if (item.match.test(norm)) {
          return {
            intent: 'run_ui_workflow',
            target: item.targetId,
            minutes: null,
            seconds: null,
            message: item.label,
            steps: [
              { type: 'navigate', target: 'SETTINGS', label: 'Ayarlar sekmesine giriliyor' },
              { type: 'click_target', target: item.targetId, label: item.label },
            ],
          };
        }
      }
    }
  }

  // Direct section entry commands ("alarmlar yerine gir", "noktalar yerine gir", etc.)
  if (/\b(alarmlar|hatirlaticilar|alarmlara|hatirlaticilara)\b/.test(norm) && /\b(gir|ac|gec|git)\b/.test(norm)) {
    return {
      intent: 'run_ui_workflow',
      target: 'navigate_reminders',
      minutes: null,
      seconds: null,
      message: '',
      steps: [{ type: 'navigate', target: 'REMINDERS', label: 'Alarmlar sekmesine giriliyor' }],
    };
  }
  if (/\b(noktalar|noktalara|koordinatlar|koordinatlara)\b/.test(norm) && /\b(gir|ac|gec|git)\b/.test(norm)) {
    return {
      intent: 'run_ui_workflow',
      target: 'navigate_coordinates',
      minutes: null,
      seconds: null,
      message: '',
      steps: [{ type: 'navigate', target: 'COORDINATES', label: 'Noktalar sekmesine giriliyor' }],
    };
  }
  if (mentionsSettings && /\b(gir|ac|gec|git)\b/.test(norm) && !/\b(wifi|bluetooth|ses|erisilebilirlik)\b/.test(norm)) {
    return {
      intent: 'run_ui_workflow',
      target: 'navigate_settings',
      minutes: null,
      seconds: null,
      message: '',
      steps: [{ type: 'navigate', target: 'SETTINGS', label: 'Ayarlar sekmesine giriliyor' }],
    };
  }

  return null;
}

export function matchLocalQuickCommand(rawPrompt: string): JarvisAction | null {
  const normRaw = normalize(rawPrompt);
  if (!normRaw) return null;
  const norm = normRaw.replace(/^jarvis\s+/, '').trim();
  if (!norm) return null;

  // 0. News Broadcast & Elaboration
  const isNewsBroadcastCommand =
    norm.includes('gundemi ac') ||
    norm.includes('gundem ac') ||
    norm.includes('haberleri ver') ||
    norm.includes('haberleri ac') ||
    norm.includes('sabah brifingi') ||
    norm.includes('sabah brifingini') ||
    norm.includes('haber bulteni') ||
    norm.includes('gundem bulteni') ||
    norm.includes('haber kanali') ||
    norm.includes('gunun haberleri') ||
    norm === 'gundem' ||
    norm === 'haberler';
  if (isNewsBroadcastCommand) {
    return {
      intent: 'open_news_broadcast',
      target: '',
      minutes: null,
      seconds: null,
      message: '',
    };
  }

  const isElaborateNewsCommand =
    norm.includes('bu haberi detaylandir') ||
    norm.includes('haberi detaylandir') ||
    norm.includes('haberin detayi') ||
    norm.includes('haberi acikla') ||
    norm === 'detaylandir';
  if (isElaborateNewsCommand) {
    return {
      intent: 'elaborate_news',
      target: '',
      minutes: null,
      seconds: null,
      message: '',
    };
  }

  // 0.5 Multi-step UI Workflows (Notes, Settings, Navigation)
  const notesWorkflow = matchNotesWorkflow(rawPrompt, norm);
  if (notesWorkflow) return notesWorkflow;

  const settingsWorkflow = matchSettingsAndNavigationWorkflow(rawPrompt, norm);
  if (settingsWorkflow) return settingsWorkflow;

  // 1. Screen note
  const isScreenNoteCommand =
    (norm.includes('ekran') &&
      (norm.includes('not al') || norm.includes('not et') || norm.includes('kaydet'))) ||
    norm.includes('not defterine kaydet') ||
    norm.includes('not defterine ekle') ||
    norm === 'not al';
  if (isScreenNoteCommand) {
    return {
      intent: 'capture_screen_note',
      target: '',
      minutes: null,
      seconds: null,
      message: '',
    };
  }

  // 2. Flashlight
  if (TORCH_ON.has(norm)) {
    return {
      intent: 'torch_control',
      target: 'on',
      minutes: null,
      seconds: null,
      message: '',
    };
  }
  if (TORCH_OFF.has(norm)) {
    return {
      intent: 'torch_control',
      target: 'off',
      minutes: null,
      seconds: null,
      message: '',
    };
  }

  // 3. Battery status
  if (
    norm.includes('sarjim kac') ||
    norm.includes('sarj yuzde') ||
    norm.includes('pil yuzde') ||
    norm.includes('pil durumu') ||
    norm.includes('sarj durumu') ||
    norm.includes('batarya durumu') ||
    norm.includes('sarj oluyor mu')
  ) {
    return {
      intent: 'battery_status',
      target: '',
      minutes: null,
      seconds: null,
      message: '',
    };
  }

  // 4. Direct System Settings shortcuts
  if (norm.includes('ayar')) {
    if (norm.includes('wifi') || norm.includes('wi fi') || norm.includes('kablosuz')) {
      return { intent: 'open_system_settings', target: 'wifi', minutes: null, seconds: null, message: '' };
    }
    if (norm.includes('bluetooth')) {
      return { intent: 'open_system_settings', target: 'bluetooth', minutes: null, seconds: null, message: '' };
    }
    if (norm.includes('ses ayar')) {
      return { intent: 'open_system_settings', target: 'sound', minutes: null, seconds: null, message: '' };
    }
    if (norm.includes('erisilebilirlik')) {
      return { intent: 'open_system_settings', target: 'accessibility', minutes: null, seconds: null, message: '' };
    }
  }

  return null;
}
