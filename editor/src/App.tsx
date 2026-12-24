import { useEffect, useId, useMemo, useRef, useState } from 'react';
import {
  ACTION_TYPES,
  cleanDialog,
  validateDialog,
  type ActionType,
  type DialogAction,
  type DialogButton,
  type DialogDef,
  type DialogInput,
  type InputType,
  type DrawnElement,
  type MenuSlot,
} from './types';
import { TEMPLATES, blankDialog } from './templates';
import { MATERIALS } from './materials';
import { renderMiniMessage } from './minimessage';
import { fetchSnapshot, parseSessionLink, pushResult, type SyncSession } from './sync';

const STORAGE_KEY = 'dialogdeck-editor-v1';

function normalize(def: DialogDef): DialogDef {
  return {
    ...def,
    type: def.type ?? 'multi_action',
    body: def.body ?? [],
    inputs: def.inputs ?? [],
    buttons: def.buttons ?? [],
    slots: def.slots ?? [],
    elements: def.elements ?? [],
  };
}

function loadInitial(): DialogDef[] {
  try {
    const raw = localStorage.getItem(STORAGE_KEY);
    if (raw) {
      const parsed = JSON.parse(raw) as DialogDef[];
      if (Array.isArray(parsed) && parsed.length > 0) return parsed.map(normalize);
    }
  } catch {
    // fall through to templates
  }
  return structuredClone(TEMPLATES);
}

function download(filename: string, text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'application/json' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  URL.revokeObjectURL(url);
}

export default function App() {
  const [dialogs, setDialogs] = useState<DialogDef[]>(loadInitial);
  const [selectedId, setSelectedId] = useState<string>(() => loadInitial()[0]?.id ?? '');
  const [notice, setNotice] = useState('');
  const [session, setSession] = useState<SyncSession | null>(null);
  const [saving, setSaving] = useState(false);
  const [selectedSlot, setSelectedSlot] = useState(13);
  const fileRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (!session) {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(dialogs));
    }
  }, [dialogs, session]);

  useEffect(() => {
    const parsed = parseSessionLink(location.hash);
    if (!parsed) return;
    setSession(parsed);
    setNotice('Loading dialogs from your server...');
    fetchSnapshot(parsed)
      .then((payload) => {
        const incoming = payload.dialogs.map(normalize);
        setDialogs(incoming.length > 0 ? incoming : [blankDialog('welcome')]);
        if (incoming[0]) setSelectedId(incoming[0].id);
        setNotice(`Connected to your server. ${incoming.length} dialog(s) loaded. Edit, then Save to server.`);
      })
      .catch((error: Error) => setNotice(error.message));
  }, []);

  async function saveToServer() {
    if (!session) return;
    setSaving(true);
    try {
      await pushResult(session, dialogs.map(cleanDialog));
      setNotice('Sent to your server. Confirm in game with /dialogdeck apply to make it live.');
    } catch (error) {
      setNotice(error instanceof Error ? error.message : 'Could not reach the relay.');
    } finally {
      setSaving(false);
    }
  }

  const selected = dialogs.find((d) => d.id === selectedId) ?? dialogs[0];
  const errors = useMemo(() => (selected ? validateDialog(selected) : []), [selected]);

  function update(mutator: (draft: DialogDef) => void) {
    if (!selected) return;
    setDialogs((all) =>
      all.map((d) => {
        if (d.id !== selected.id) return d;
        const draft = structuredClone(d);
        mutator(draft);
        return draft;
      }),
    );
  }

  function renameId(next: string) {
    const old = selected.id;
    update((d) => {
      d.id = next;
    });
    setSelectedId(next);
    void old;
  }

  function addDialog(from?: DialogDef) {
    const base = from ? structuredClone(from) : blankDialog('new-dialog');
    let id = base.id;
    let n = 2;
    while (dialogs.some((d) => d.id === id)) {
      id = `${base.id}-${n++}`;
    }
    base.id = id;
    setDialogs((all) => [...all, base]);
    setSelectedId(id);
  }

  function deleteDialog() {
    if (!selected || dialogs.length <= 1) return;
    const rest = dialogs.filter((d) => d.id !== selected.id);
    setDialogs(rest);
    setSelectedId(rest[0].id);
  }

  function importFile(file: File) {
    file.text().then((text) => {
      try {
        const parsed = JSON.parse(text) as DialogDef | DialogDef[];
        const incoming = Array.isArray(parsed) ? parsed : [parsed];
        setDialogs((all) => {
          const merged = [...all];
          for (const def of incoming) {
            const normalized = normalize(def);
            const idx = merged.findIndex((d) => d.id === normalized.id);
            if (idx >= 0) merged[idx] = normalized;
            else merged.push(normalized);
          }
          return merged;
        });
        if (incoming[0]) setSelectedId(incoming[0].id);
        setNotice(`Imported ${incoming.length} dialog(s).`);
      } catch {
        setNotice('That file is not valid dialog JSON.');
      }
    });
  }

  if (!selected) return <p style={{ padding: 24 }}>No dialogs. Reload the page.</p>;

  return (
    <div className="layout">
      <aside className="sidebar">
        <h1>DialogDeck</h1>
        <p className="sub">Free native dialog menus, with a web editor.</p>
        <div className="dialog-list">
          {dialogs.map((d) => (
            <button
              key={d.id}
              className={d.id === selected.id ? 'dialog-item active' : 'dialog-item'}
              onClick={() => setSelectedId(d.id)}
            >
              {d.id}
              {d.type === 'inventory' && <span className="kind-tag">menu</span>}
              {d.type === 'drawn' && <span className="kind-tag">drawn</span>}
            </button>
          ))}
        </div>
        <div className="row">
          <button onClick={() => addDialog()}>New</button>
          <button onClick={() => addDialog(selected)}>Duplicate</button>
          <button onClick={deleteDialog} disabled={dialogs.length <= 1}>
            Delete
          </button>
        </div>
        <h2>Templates</h2>
        <div className="row wrap">
          {TEMPLATES.map((t) => (
            <button key={t.id} onClick={() => addDialog(t)}>
              {t.id}
            </button>
          ))}
        </div>
        <h2>Files</h2>
        <div className="col">
          <button
            onClick={() => download(`${selected.id.replaceAll('/', '-')}.json`, JSON.stringify(cleanDialog(selected), null, 2))}
          >
            Export this dialog
          </button>
          <button onClick={() => download('dialogdeck-dialogs.json', JSON.stringify(dialogs.map(cleanDialog), null, 2))}>
            Export all
          </button>
          <button onClick={() => fileRef.current?.click()}>Import JSON</button>
          <input
            ref={fileRef}
            type="file"
            accept="application/json"
            hidden
            onChange={(e) => {
              const file = e.target.files?.[0];
              if (file) importFile(file);
              e.target.value = '';
            }}
          />
        </div>
        {session ? (
          <div className="col">
            <button className="primary" onClick={saveToServer} disabled={saving}>
              {saving ? 'Saving...' : 'Save to server'}
            </button>
            <p className="hint">
              You are editing a live server session. Nothing changes in game until an admin confirms
              with <code>/dialogdeck apply</code>.
            </p>
          </div>
        ) : (
          <p className="hint">
            Run <code>/dialogdeck editor</code> in game for a link that syncs edits back to your
            server. Or drop exported files into <code>plugins/DialogDeck/dialogs/</code> and run{' '}
            <code>/dialogdeck reload</code>.
          </p>
        )}
        {notice && <p className="notice">{notice}</p>}
      </aside>

      <main className="editor">
        <section>
          <h2>Dialog</h2>
          <label>
            id
            <input value={selected.id} onChange={(e) => renameId(e.target.value)} />
          </label>
          <label>
            title (MiniMessage)
            <input value={selected.title} onChange={(e) => update((d) => (d.title = e.target.value))} />
          </label>
          <div className="row">
            <label>
              type
              <select
                value={selected.type}
                onChange={(e) =>
                  update((d) => {
                    d.type = e.target.value as DialogDef['type'];
                    if (d.type === 'drawn') {
                      d.canvas = d.canvas ?? { width: 256, height: 144 };
                      d.elements = d.elements ?? [];
                    }
                  })
                }
              >
                <option value="multi_action">multi_action</option>
                <option value="confirmation">confirmation</option>
                <option value="notice">notice</option>
                <option value="inventory">inventory (chest menu)</option>
                <option value="drawn">drawn (picture screen)</option>
              </select>
            </label>
            {selected.type !== 'inventory' && (
              <label>
                columns
                <input
                  type="number"
                  min={1}
                  max={4}
                  value={selected.columns ?? 2}
                  onChange={(e) => update((d) => (d.columns = Number(e.target.value)))}
                />
              </label>
            )}
            <label>
              permission (optional)
              <input
                value={selected.permission ?? ''}
                placeholder="dialogdeck.open"
                onChange={(e) => update((d) => (d.permission = e.target.value || undefined))}
              />
            </label>
          </div>
          {errors.length > 0 && (
            <ul className="errors">
              {errors.map((e) => (
                <li key={e}>{e}</li>
              ))}
            </ul>
          )}
        </section>

        {selected.type === 'drawn' ? (
          <>
            <DrawnEditor def={selected} update={update} />
            <ButtonsSection def={selected} update={update} />
          </>
        ) : selected.type === 'inventory' ? (
          <MenuEditor
            def={selected}
            selectedSlot={selectedSlot}
            onSelectSlot={setSelectedSlot}
            update={update}
          />
        ) : (
          <>
        <section>
          <h2>Body</h2>
          {selected.body.map((element, i) => (
            <div className="card" key={i}>
              <div className="row">
                <select
                  value={element.type}
                  onChange={(e) => update((d) => (d.body[i].type = e.target.value as 'text' | 'item'))}
                >
                  <option value="text">text</option>
                  <option value="item">item</option>
                </select>
                {element.type === 'text' ? (
                  <input
                    className="grow"
                    value={element.text ?? ''}
                    placeholder="Body text (MiniMessage)"
                    onChange={(e) => update((d) => (d.body[i].text = e.target.value))}
                  />
                ) : (
                  <>
                    <input
                      className="grow"
                      value={element.material ?? ''}
                      placeholder="Material, e.g. COMPASS"
                      onChange={(e) => update((d) => (d.body[i].material = e.target.value))}
                    />
                    <input
                      type="number"
                      min={1}
                      max={64}
                      value={element.amount ?? 1}
                      onChange={(e) => update((d) => (d.body[i].amount = Number(e.target.value)))}
                    />
                  </>
                )}
                <button onClick={() => update((d) => d.body.splice(i, 1))}>Remove</button>
              </div>
            </div>
          ))}
          <button onClick={() => update((d) => d.body.push({ type: 'text', text: '' }))}>Add body element</button>
        </section>

        <section>
          <h2>Inputs</h2>
          {selected.inputs.map((input, i) => (
            <InputEditor
              key={i}
              input={input}
              onChange={(next) => update((d) => (d.inputs[i] = next))}
              onRemove={() => update((d) => d.inputs.splice(i, 1))}
            />
          ))}
          <button
            onClick={() =>
              update((d) =>
                d.inputs.push({ key: `input_${d.inputs.length + 1}`, type: 'text', label: 'Label', width: 200 }),
              )
            }
          >
            Add input
          </button>
          <p className="hint">
            Use values in action values with <code>{'{input:key}'}</code>.
          </p>
        </section>

        <ButtonsSection def={selected} update={update} />
          </>
        )}
      </main>

      <aside className="preview-pane">
        <h2>Preview</h2>
        <Preview def={selected} />
        <p className="hint">
          {selected.type === 'inventory'
            ? 'Approximate. Slot labels show item names; the game shows real items.'
            : selected.type === 'drawn'
              ? 'Approximate. Images are placeholders here; in game they come from the resource pack. Text renders under the picture.'
              : 'Approximate. The game client lays dialogs out itself.'}
        </p>
        <details>
          <summary>JSON</summary>
          <pre>{JSON.stringify(cleanDialog(selected), null, 2)}</pre>
        </details>
      </aside>
    </div>
  );
}

function ButtonsSection({
  def,
  update,
}: {
  def: DialogDef;
  update: (mutator: (draft: DialogDef) => void) => void;
}) {
  const selected = def;
  return (
    <section>
          <h2>Buttons</h2>
          {selected.buttons.map((button, i) => (
            <ButtonEditor
              key={i}
              button={button}
              onChange={(next) => update((d) => (d.buttons[i] = next))}
              onRemove={() => update((d) => d.buttons.splice(i, 1))}
            />
          ))}
          <button
            onClick={() => update((d) => d.buttons.push({ label: 'Button', actions: [{ type: 'close' }] }))}
          >
            Add button
          </button>
          <h3>Exit button</h3>
          {selected.exitButton ? (
            <ButtonEditor
              button={selected.exitButton}
              onChange={(next) => update((d) => (d.exitButton = next))}
              onRemove={() => update((d) => (d.exitButton = undefined))}
            />
          ) : (
            <button
              onClick={() => update((d) => (d.exitButton = { label: 'Close', actions: [{ type: 'close' }] }))}
            >
              Add exit button
            </button>
          )}
        </section>
  );
}

function InputEditor({
  input,
  onChange,
  onRemove,
}: {
  input: DialogInput;
  onChange: (next: DialogInput) => void;
  onRemove: () => void;
}) {
  const set = (patch: Partial<DialogInput>) => onChange({ ...input, ...patch });
  return (
    <div className="card">
      <div className="row">
        <input value={input.key} placeholder="key" onChange={(e) => set({ key: e.target.value })} />
        <select value={input.type} onChange={(e) => set({ type: e.target.value as InputType })}>
          <option value="text">text</option>
          <option value="bool">bool</option>
          <option value="single_option">single_option</option>
          <option value="number_range">number_range</option>
        </select>
        <input className="grow" value={input.label} placeholder="Label" onChange={(e) => set({ label: e.target.value })} />
        <button onClick={onRemove}>Remove</button>
      </div>
      {input.type === 'text' && (
        <div className="row">
          <label>
            initial
            <input value={input.initial ?? ''} onChange={(e) => set({ initial: e.target.value || undefined })} />
          </label>
          <label>
            max length
            <input
              type="number"
              value={input.maxLength ?? ''}
              onChange={(e) => set({ maxLength: e.target.value ? Number(e.target.value) : undefined })}
            />
          </label>
        </div>
      )}
      {input.type === 'bool' && (
        <label className="row">
          <input
            type="checkbox"
            checked={input.initialBool ?? false}
            onChange={(e) => set({ initialBool: e.target.checked })}
          />
          starts checked
        </label>
      )}
      {input.type === 'single_option' && (
        <label>
          options, one per line as id=Label
          <textarea
            rows={3}
            value={(input.options ?? []).map((o) => `${o.id}=${o.label ?? o.id}`).join('\n')}
            onChange={(e) =>
              set({
                options: e.target.value
                  .split('\n')
                  .filter((line) => line.trim())
                  .map((line, idx) => {
                    const [id, ...rest] = line.split('=');
                    return { id: id.trim(), label: rest.join('=').trim() || id.trim(), initial: idx === 0 };
                  }),
              })
            }
          />
        </label>
      )}
      {input.type === 'number_range' && (
        <div className="row">
          {(['min', 'max', 'initialNumber', 'step'] as const).map((field) => (
            <label key={field}>
              {field}
              <input
                type="number"
                value={input[field] ?? ''}
                onChange={(e) => set({ [field]: e.target.value ? Number(e.target.value) : undefined })}
              />
            </label>
          ))}
        </div>
      )}
    </div>
  );
}

function ButtonEditor({
  button,
  onChange,
  onRemove,
}: {
  button: DialogButton;
  onChange: (next: DialogButton) => void;
  onRemove: () => void;
}) {
  const set = (patch: Partial<DialogButton>) => onChange({ ...button, ...patch });
  return (
    <div className="card">
      <div className="row">
        <input className="grow" value={button.label} placeholder="Label" onChange={(e) => set({ label: e.target.value })} />
        <input
          value={button.tooltip ?? ''}
          placeholder="Tooltip (optional)"
          onChange={(e) => set({ tooltip: e.target.value || undefined })}
        />
        <button onClick={onRemove}>Remove</button>
      </div>
      <ActionListEditor actions={button.actions} onChange={(actions) => set({ actions })} />
    </div>
  );
}

function ActionListEditor({
  actions,
  onChange,
}: {
  actions: DialogAction[];
  onChange: (next: DialogAction[]) => void;
}) {
  return (
    <>
      {actions.map((action, i) => (
        <div className="row" key={i}>
          <select
            value={action.type}
            onChange={(e) => {
              const next = [...actions];
              next[i] = { ...action, type: e.target.value as ActionType };
              onChange(next);
            }}
          >
            {ACTION_TYPES.map((t) => (
              <option key={t} value={t}>
                {t}
              </option>
            ))}
          </select>
          {action.type !== 'close' && (
            <input
              className="grow"
              value={action.value ?? ''}
              placeholder={actionPlaceholder(action.type)}
              onChange={(e) => {
                const next = [...actions];
                next[i] = { ...action, value: e.target.value };
                onChange(next);
              }}
            />
          )}
          <button onClick={() => onChange(actions.filter((_, idx) => idx !== i))}>✕</button>
        </div>
      ))}
      <button onClick={() => onChange([...actions, { type: 'message', value: '' }])}>Add action</button>
    </>
  );
}

function MaterialPicker({
  value,
  placeholder,
  onChange,
}: {
  value: string;
  placeholder?: string;
  onChange: (next: string) => void;
}) {
  const listId = useId();
  return (
    <>
      <input
        className="grow"
        value={value}
        placeholder={placeholder ?? 'Material, e.g. COMPASS'}
        list={listId}
        onChange={(e) => onChange(e.target.value.toUpperCase())}
      />
      <datalist id={listId}>
        {MATERIALS.map((m) => (
          <option key={m} value={m} />
        ))}
      </datalist>
    </>
  );
}

function MenuEditor({
  def,
  selectedSlot,
  onSelectSlot,
  update,
}: {
  def: DialogDef;
  selectedSlot: number;
  onSelectSlot: (slot: number) => void;
  update: (mutator: (draft: DialogDef) => void) => void;
}) {
  const rows = def.rows ?? 3;
  const slots = def.slots ?? [];
  const itemAt = (slot: number) => slots.find((item) => item.slot === slot);
  const effectiveSlot = Math.min(selectedSlot, rows * 9 - 1);
  const selected = itemAt(effectiveSlot);
  const [borderMaterial, setBorderMaterial] = useState('BLACK_STAINED_GLASS_PANE');

  function setItem(next: MenuSlot | undefined) {
    update((d) => {
      d.slots = (d.slots ?? []).filter((item) => item.slot !== effectiveSlot);
      if (next) d.slots.push(next);
      d.slots.sort((a, b) => a.slot - b.slot);
    });
  }

  function fillBorder() {
    update((d) => {
      const border = new Set<number>();
      for (let i = 0; i < rows * 9; i++) {
        const row = Math.floor(i / 9);
        const col = i % 9;
        if (row === 0 || row === rows - 1 || col === 0 || col === 8) border.add(i);
      }
      d.slots = (d.slots ?? []).filter((item) => !border.has(item.slot));
      for (const slot of border) {
        d.slots.push({ slot, material: borderMaterial || 'BLACK_STAINED_GLASS_PANE', name: ' ', actions: [] });
      }
      d.slots.sort((a, b) => a.slot - b.slot);
    });
  }

  return (
    <section>
      <h2>Menu</h2>
      <div className="row">
        <label>
          rows
          <select
            value={rows}
            onChange={(e) => update((d) => (d.rows = Number(e.target.value)))}
          >
            {[1, 2, 3, 4, 5, 6].map((r) => (
              <option key={r} value={r}>
                {r} ({r * 9} slots)
              </option>
            ))}
          </select>
        </label>
        <label>
          filler material (optional, fills empty slots)
          <MaterialPicker
            value={def.filler ?? ''}
            placeholder="e.g. GRAY_STAINED_GLASS_PANE"
            onChange={(next) => update((d) => (d.filler = next || undefined))}
          />
        </label>
      </div>
      <div className="row">
        <label>
          border material
          <MaterialPicker value={borderMaterial} onChange={setBorderMaterial} />
        </label>
        <button onClick={fillBorder}>Fill border</button>
      </div>
      <p className="hint">Fill border replaces items on the edge slots with plain panes. Click a slot to edit it.</p>
      <h3>Background image (resource pack)</h3>
      {def.background ? (
        <div className="card">
          <div className="row">
            <label>
              asset name
              <input
                value={def.background.asset}
                placeholder="e.g. example_hub"
                onChange={(e) =>
                  update((d) => {
                    if (d.background) d.background.asset = e.target.value;
                  })
                }
              />
            </label>
            <button onClick={() => update((d) => (d.background = undefined))}>
              Remove background
            </button>
          </div>
          <div className="row">
            <label>
              offset X (default -8)
              <input
                type="number"
                min={-256}
                max={256}
                value={def.background.offsetX ?? ''}
                placeholder="-8"
                onChange={(e) =>
                  update((d) => {
                    if (d.background)
                      d.background.offsetX = e.target.value ? Number(e.target.value) : undefined;
                  })
                }
              />
            </label>
            <label>
              offset Y (default 0, positive moves down)
              <input
                type="number"
                min={-128}
                max={256}
                value={def.background.offsetY ?? ''}
                placeholder="0"
                onChange={(e) =>
                  update((d) => {
                    if (d.background)
                      d.background.offsetY = e.target.value ? Number(e.target.value) : undefined;
                  })
                }
              />
            </label>
            <label>
              height (default: PNG height)
              <input
                type="number"
                min={1}
                max={512}
                value={def.background.height ?? ''}
                placeholder="auto"
                onChange={(e) =>
                  update((d) => {
                    if (d.background)
                      d.background.height = e.target.value ? Number(e.target.value) : undefined;
                  })
                }
              />
            </label>
            <label className="row">
              <input
                type="checkbox"
                checked={def.background.showTitle ?? true}
                onChange={(e) =>
                  update((d) => {
                    if (d.background)
                      d.background.showTitle = e.target.checked ? undefined : false;
                  })
                }
              />
              show text title
            </label>
          </div>
          <p className="hint">
            The PNG lives on the server at plugins/DialogDeck/assets/{def.background.asset || '<asset>'}.png
            and does not sync with the editor. After adding or changing it, run
            /dialogdeck pack build on the server, host pack.zip, and set pack-url in
            config.yml. A full chest image is 176 wide and {114 + 18 * rows} tall for {rows} rows.
          </p>
        </div>
      ) : (
        <button onClick={() => update((d) => (d.background = { asset: 'example_hub' }))}>
          Add background image
        </button>
      )}
      <div className="menu-grid" style={{ gridTemplateRows: `repeat(${rows}, 1fr)` }}>
        {Array.from({ length: rows * 9 }, (_, slot) => {
          const item = itemAt(slot);
          const classes = ['menu-slot'];
          if (slot === effectiveSlot) classes.push('selected');
          if (item) classes.push('filled');
          else if (def.filler) classes.push('filler');
          return (
            <button key={slot} className={classes.join(' ')} onClick={() => onSelectSlot(slot)}>
              <span className="slot-num">{slot}</span>
              <span className="slot-material">{item ? item.material : def.filler ?? ''}</span>
              {item?.name?.trim() && <span className="slot-name">{renderMiniMessage(item.name)}</span>}
            </button>
          );
        })}
      </div>
      <h3>Slot {effectiveSlot}</h3>
      {selected ? (
        <SlotEditor
          item={selected}
          onChange={(next) => setItem(next)}
          onRemove={() => setItem(undefined)}
        />
      ) : (
        <button
          onClick={() =>
            setItem({ slot: effectiveSlot, material: 'COMPASS', name: 'Item', actions: [] })
          }
        >
          Add item to slot {effectiveSlot}
        </button>
      )}
    </section>
  );
}

function SlotEditor({
  item,
  onChange,
  onRemove,
}: {
  item: MenuSlot;
  onChange: (next: MenuSlot) => void;
  onRemove: () => void;
}) {
  const set = (patch: Partial<MenuSlot>) => onChange({ ...item, ...patch });
  return (
    <div className="card">
      <div className="row">
        <MaterialPicker value={item.material} onChange={(material) => set({ material })} />
        <label>
          amount
          <input
            type="number"
            min={1}
            max={64}
            value={item.amount ?? 1}
            onChange={(e) => set({ amount: Number(e.target.value) })}
          />
        </label>
        <button onClick={onRemove}>Clear slot</button>
      </div>
      <label>
        name (MiniMessage)
        <input value={item.name ?? ''} placeholder="Item name" onChange={(e) => set({ name: e.target.value || undefined })} />
      </label>
      <label>
        lore, one line per row (MiniMessage)
        <textarea
          rows={3}
          value={(item.lore ?? []).join('\n')}
          onChange={(e) => set({ lore: e.target.value ? e.target.value.split('\n') : undefined })}
        />
      </label>
      <div className="row">
        <label className="row">
          <input
            type="checkbox"
            checked={item.glow ?? false}
            onChange={(e) => set({ glow: e.target.checked || undefined })}
          />
          glow
        </label>
        <label>
          custom model data (optional)
          <input
            type="number"
            value={item.customModelData ?? ''}
            onChange={(e) =>
              set({ customModelData: e.target.value ? Number(e.target.value) : undefined })
            }
          />
        </label>
      </div>
      <h3>Left click actions</h3>
      <ActionListEditor actions={item.actions} onChange={(actions) => set({ actions })} />
      <h3>Right click actions (empty = same as left)</h3>
      <ActionListEditor
        actions={item.rightActions ?? []}
        onChange={(rightActions) => set({ rightActions: rightActions.length ? rightActions : undefined })}
      />
      <h3>Shift click actions (empty = same as left)</h3>
      <ActionListEditor
        actions={item.shiftActions ?? []}
        onChange={(shiftActions) => set({ shiftActions: shiftActions.length ? shiftActions : undefined })}
      />
    </div>
  );
}

function actionPlaceholder(type: ActionType): string {
  switch (type) {
    case 'open':
      return 'dialog or menu id';
    case 'open_dialog':
      return 'dialog id';
    case 'open_menu':
      return 'menu id';
    case 'player_command':
    case 'console_command':
    case 'suggest_command':
      return 'command, no leading slash';
    case 'open_url':
      return 'https://example.com';
    case 'sound':
      return 'minecraft:ui.button.click';
    default:
      return 'value';
  }
}

function Preview({ def }: { def: DialogDef }) {
  if (def.type === 'inventory') return <MenuPreview def={def} />;
  if (def.type === 'drawn') return <DrawnPreview def={def} />;
  const columns = def.type === 'multi_action' ? def.columns ?? 2 : def.buttons.length || 1;
  return (
    <div className="mc-dialog">
      <div className="mc-title">{renderMiniMessage(def.title)}</div>
      {def.body.map((element, i) =>
        element.type === 'item' ? (
          <div className="mc-item" key={i} title={element.material}>
            {element.material ?? '?'}
            {(element.amount ?? 1) > 1 ? ` ×${element.amount}` : ''}
          </div>
        ) : (
          <p className="mc-body" key={i}>
            {renderMiniMessage(element.text ?? '')}
          </p>
        ),
      )}
      {def.inputs.map((input) => (
        <div className="mc-input" key={input.key}>
          <span>{renderMiniMessage(input.label)}</span>
          {input.type === 'text' && <input disabled value={input.initial ?? ''} placeholder={input.label} />}
          {input.type === 'bool' && <input type="checkbox" disabled checked={input.initialBool ?? false} />}
          {input.type === 'single_option' && (
            <button className="mc-button" disabled>
              {input.options?.find((o) => o.initial)?.label ?? input.options?.[0]?.label ?? 'Choose'}
            </button>
          )}
          {input.type === 'number_range' && (
            <input
              type="range"
              disabled
              min={input.min ?? 0}
              max={input.max ?? 100}
              value={input.initialNumber ?? input.min ?? 0}
            />
          )}
        </div>
      ))}
      <div className="mc-buttons" style={{ gridTemplateColumns: `repeat(${Math.max(columns, 1)}, 1fr)` }}>
        {def.buttons.map((button, i) => (
          <button className="mc-button" key={i} title={button.tooltip}>
            {renderMiniMessage(button.label)}
          </button>
        ))}
      </div>
      {def.exitButton && def.type === 'multi_action' && (
        <button className="mc-button mc-exit">{renderMiniMessage(def.exitButton.label)}</button>
      )}
    </div>
  );
}

function MenuPreview({ def }: { def: DialogDef }) {
  const rows = def.rows ?? 3;
  const itemAt = (slot: number) => (def.slots ?? []).find((item) => item.slot === slot);
  return (
    <div className="mc-chest">
      {def.background && (
        <div className="mc-chest-background">
          background: {def.background.asset}.png (drawn in game from the resource pack)
        </div>
      )}
      <div className="mc-chest-title">
        {def.background && def.background.showTitle === false ? '' : renderMiniMessage(def.title)}
      </div>
      <div className="mc-chest-grid">
        {Array.from({ length: rows * 9 }, (_, slot) => {
          const item = itemAt(slot);
          const label = item?.name?.trim() ? item.name : item?.material ?? def.filler ?? '';
          return (
            <div
              key={slot}
              className={item ? 'mc-chest-slot filled' : 'mc-chest-slot'}
              title={item ? `${item.material} (slot ${slot})` : `slot ${slot}`}
            >
              {label ? renderMiniMessage(label) : ''}
              {item && (item.amount ?? 1) > 1 && <span className="mc-chest-amount">{item.amount}</span>}
            </div>
          );
        })}
      </div>
    </div>
  );
}

function DrawnEditor({
  def,
  update,
}: {
  def: DialogDef;
  update: (mutator: (draft: DialogDef) => void) => void;
}) {
  const canvas = def.canvas ?? { width: 256, height: 144 };
  const elements = def.elements ?? [];
  const [selectedIndex, setSelectedIndex] = useState(0);
  const canvasRef = useRef<HTMLDivElement>(null);
  const dragRef = useRef<{ index: number; dx: number; dy: number } | null>(null);
  const selected = elements[Math.min(selectedIndex, Math.max(elements.length - 1, 0))];

  function setElement(index: number, patch: Partial<DrawnElement>) {
    update((d) => {
      d.elements = d.elements ?? [];
      d.elements[index] = { ...d.elements[index], ...patch };
    });
  }

  function moveElement(index: number, delta: number) {
    const target = index + delta;
    if (target < 0 || target >= elements.length) return;
    update((d) => {
      const list = d.elements ?? [];
      const [item] = list.splice(index, 1);
      list.splice(target, 0, item);
      d.elements = list;
    });
    setSelectedIndex(target);
  }

  function onPointerDown(index: number, event: React.PointerEvent) {
    const rect = canvasRef.current?.getBoundingClientRect();
    if (!rect) return;
    const element = elements[index];
    dragRef.current = {
      index,
      dx: ((event.clientX - rect.left) / rect.width) * canvas.width - element.x,
      dy: ((event.clientY - rect.top) / rect.height) * canvas.height - element.y,
    };
    setSelectedIndex(index);
    (event.target as HTMLElement).setPointerCapture(event.pointerId);
  }

  function onPointerMove(event: React.PointerEvent) {
    const drag = dragRef.current;
    const rect = canvasRef.current?.getBoundingClientRect();
    if (!drag || !rect) return;
    const element = elements[drag.index];
    if (!element) return;
    const w = element.width ?? 80;
    const h = element.type === 'image' ? element.height ?? 32 : 12;
    const x = Math.round(
      Math.max(0, Math.min(canvas.width - Math.min(w, canvas.width),
        ((event.clientX - rect.left) / rect.width) * canvas.width - drag.dx)),
    );
    const y = Math.round(
      Math.max(0, Math.min(canvas.height - Math.min(h, canvas.height),
        ((event.clientY - rect.top) / rect.height) * canvas.height - drag.dy)),
    );
    if (x !== element.x || y !== element.y) setElement(drag.index, { x, y });
  }

  return (
    <section>
      <h2>Drawn canvas</h2>
      <div className="row">
        <label>
          canvas width (64 to 512)
          <input
            type="number"
            min={64}
            max={512}
            value={canvas.width}
            onChange={(e) =>
              update((d) => {
                d.canvas = { ...(d.canvas ?? canvas), width: Number(e.target.value) };
              })
            }
          />
        </label>
        <label>
          canvas height (32 to 512)
          <input
            type="number"
            min={32}
            max={512}
            value={canvas.height}
            onChange={(e) =>
              update((d) => {
                d.canvas = { ...(d.canvas ?? canvas), height: Number(e.target.value) };
              })
            }
          />
        </label>
        <label>
          background asset (optional)
          <input
            value={canvas.background ?? ''}
            placeholder="e.g. drawn_example"
            onChange={(e) =>
              update((d) => {
                d.canvas = {
                  ...(d.canvas ?? canvas),
                  background: e.target.value || undefined,
                };
              })
            }
          />
        </label>
      </div>
      <p className="hint">
        Drag elements to position them. Image PNGs live on the server at
        plugins/DialogDeck/assets/ and do not sync with the editor; after adding one, run
        /dialogdeck pack build on the server and host the pack (pack-url in config.yml).
        Without the pack, players see the title, text elements and buttons only. Buttons stay
        native dialog buttons in a grid under the picture.
      </p>
      <div
        ref={canvasRef}
        className="drawn-canvas"
        style={{ aspectRatio: `${canvas.width} / ${canvas.height}` }}
        onPointerMove={onPointerMove}
        onPointerUp={() => (dragRef.current = null)}
      >
        {canvas.background && (
          <div className="drawn-background">background: {canvas.background}.png</div>
        )}
        {elements.map((element, i) => (
          <div
            key={i}
            className={
              'drawn-element' + (i === selectedIndex ? ' selected' : '') +
              (element.type === 'image' ? ' image' : ' text')
            }
            style={{
              left: `${(element.x / canvas.width) * 100}%`,
              top: `${(element.y / canvas.height) * 100}%`,
              width:
                element.type === 'image'
                  ? `${((element.width ?? 32) / canvas.width) * 100}%`
                  : undefined,
              height:
                element.type === 'image'
                  ? `${((element.height ?? 32) / canvas.height) * 100}%`
                  : undefined,
            }}
            onPointerDown={(e) => onPointerDown(i, e)}
          >
            {element.type === 'image'
              ? `${element.asset ?? 'image'}.png`
              : renderMiniMessage(element.text ?? '')}
          </div>
        ))}
      </div>
      <div
        className="drawn-button-zone"
        style={{ gridTemplateColumns: `repeat(${Math.max(def.columns ?? 2, 1)}, 1fr)` }}
      >
        {def.buttons.map((button, i) => (
          <button className="mc-button" key={i} disabled title={button.tooltip}>
            {renderMiniMessage(button.label)}
          </button>
        ))}
      </div>
      <p className="hint">Button zone under the picture, {def.columns ?? 2} column(s). Edit buttons below.</p>
      <div className="row">
        <button
          onClick={() => {
            update((d) => {
              d.elements = d.elements ?? [];
              d.elements.push({ type: 'image', asset: 'example_hub', x: 8, y: 8, width: 48, height: 48 });
            });
            setSelectedIndex(elements.length);
          }}
        >
          Add image element
        </button>
        <button
          onClick={() => {
            update((d) => {
              d.elements = d.elements ?? [];
              d.elements.push({ type: 'text', x: 8, y: 8, text: 'Text' });
            });
            setSelectedIndex(elements.length);
          }}
        >
          Add text element
        </button>
      </div>
      <h3>Elements (draw order, later paints over earlier)</h3>
      {elements.map((element, i) => (
        <div className="row" key={i}>
          <button
            className={i === selectedIndex ? 'dialog-item active grow' : 'dialog-item grow'}
            onClick={() => setSelectedIndex(i)}
          >
            {i + 1}. {element.type}
            {element.type === 'image' ? ` ${element.asset ?? ''}` : ` ${element.text ?? ''}`}
            {` at ${element.x},${element.y}`}
          </button>
          <button onClick={() => moveElement(i, -1)} disabled={i === 0}>↑</button>
          <button onClick={() => moveElement(i, 1)} disabled={i === elements.length - 1}>↓</button>
          <button
            onClick={() => {
              update((d) => (d.elements ?? []).splice(i, 1));
              setSelectedIndex(Math.max(0, i - 1));
            }}
          >
            ✕
          </button>
        </div>
      ))}
      {selected && (
        <div className="card">
          <h3>Element {Math.min(selectedIndex, elements.length - 1) + 1}: {selected.type}</h3>
          {selected.type === 'image' ? (
            <label>
              asset name
              <input
                value={selected.asset ?? ''}
                placeholder="e.g. example_hub"
                onChange={(e) => setElement(selectedIndex, { asset: e.target.value })}
              />
            </label>
          ) : (
            <label>
              text (MiniMessage, {'{player}'} and {'{uuid}'} work)
              <input
                value={selected.text ?? ''}
                onChange={(e) => setElement(selectedIndex, { text: e.target.value })}
              />
            </label>
          )}
          <div className="row">
            <label>
              x
              <input
                type="number"
                value={selected.x}
                onChange={(e) => setElement(selectedIndex, { x: Number(e.target.value) })}
              />
            </label>
            <label>
              y
              <input
                type="number"
                value={selected.y}
                onChange={(e) => setElement(selectedIndex, { y: Number(e.target.value) })}
              />
            </label>
            {selected.type === 'image' && (
              <>
                <label>
                  width
                  <input
                    type="number"
                    min={1}
                    max={512}
                    value={selected.width ?? 32}
                    onChange={(e) => setElement(selectedIndex, { width: Number(e.target.value) })}
                  />
                </label>
                <label>
                  height
                  <input
                    type="number"
                    min={1}
                    max={512}
                    value={selected.height ?? 32}
                    onChange={(e) => setElement(selectedIndex, { height: Number(e.target.value) })}
                  />
                </label>
              </>
            )}
          </div>
          {selected.type === 'text' && (
            <p className="hint">
              In game, text renders under the picture shifted to x; native dialog text cannot
              float at an arbitrary y inside the picture. Bake fixed labels into the background
              art when exact placement matters.
            </p>
          )}
        </div>
      )}
    </section>
  );
}

function DrawnPreview({ def }: { def: DialogDef }) {
  const canvas = def.canvas ?? { width: 256, height: 144 };
  const elements = def.elements ?? [];
  const columns = def.buttons.length <= 1 ? 1 : def.columns ?? 2;
  return (
    <div className="mc-dialog">
      <div className="mc-title">{renderMiniMessage(def.title)}</div>
      <div
        className="drawn-canvas preview"
        style={{ aspectRatio: `${canvas.width} / ${canvas.height}` }}
      >
        {canvas.background && (
          <div className="drawn-background">background: {canvas.background}.png</div>
        )}
        {elements
          .filter((element) => element.type === 'image')
          .map((element, i) => (
            <div
              key={i}
              className="drawn-element image"
              style={{
                left: `${(element.x / canvas.width) * 100}%`,
                top: `${(element.y / canvas.height) * 100}%`,
                width: `${((element.width ?? 32) / canvas.width) * 100}%`,
                height: `${((element.height ?? 32) / canvas.height) * 100}%`,
              }}
            >
              {element.asset ?? 'image'}.png
            </div>
          ))}
      </div>
      {elements
        .filter((element) => element.type === 'text')
        .map((element, i) => (
          <p
            className="mc-body"
            key={i}
            style={{ marginLeft: `${(element.x / canvas.width) * 100}%` }}
          >
            {renderMiniMessage(element.text ?? '')}
          </p>
        ))}
      <div
        className="mc-buttons"
        style={{ gridTemplateColumns: `repeat(${Math.max(columns, 1)}, 1fr)` }}
      >
        {def.buttons.map((button, i) => (
          <button className="mc-button" key={i} title={button.tooltip}>
            {renderMiniMessage(button.label)}
          </button>
        ))}
      </div>
      {def.exitButton && def.buttons.length > 1 && (
        <button className="mc-button mc-exit">{renderMiniMessage(def.exitButton.label)}</button>
      )}
    </div>
  );
}
