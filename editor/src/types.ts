// Mirrors shared/dialog.schema.json and the plugin's DialogDef record.

export type DialogType = 'notice' | 'confirmation' | 'multi_action' | 'inventory' | 'drawn';
export type BodyType = 'text' | 'item';
export type InputType = 'text' | 'bool' | 'single_option' | 'number_range';
export type ActionType =
  | 'open'
  | 'open_dialog'
  | 'open_menu'
  | 'player_command'
  | 'console_command'
  | 'message'
  | 'open_url'
  | 'suggest_command'
  | 'copy_to_clipboard'
  | 'sound'
  | 'close';

export interface BodyElement {
  type: BodyType;
  text?: string;
  width?: number;
  material?: string;
  amount?: number;
}

export interface InputOption {
  id: string;
  label?: string;
  initial?: boolean;
}

export interface DialogInput {
  key: string;
  type: InputType;
  label: string;
  width?: number;
  labelVisible?: boolean;
  initial?: string;
  initialBool?: boolean;
  initialNumber?: number;
  maxLength?: number;
  onTrue?: string;
  onFalse?: string;
  options?: InputOption[];
  min?: number;
  max?: number;
  step?: number;
  labelFormat?: string;
}

export interface DialogAction {
  type: ActionType;
  value?: string;
}

export interface DialogButton {
  label: string;
  tooltip?: string;
  width?: number;
  actions: DialogAction[];
}

export interface MenuSlot {
  slot: number;
  material: string;
  amount?: number;
  name?: string;
  lore?: string[];
  glow?: boolean;
  customModelData?: number;
  actions: DialogAction[];
  rightActions?: DialogAction[];
  shiftActions?: DialogAction[];
}

export interface MenuBackground {
  asset: string;
  offsetX?: number;
  offsetY?: number;
  height?: number;
  showTitle?: boolean;
}

export interface DrawnCanvas {
  width: number;
  height: number;
  background?: string;
}

export interface DrawnElement {
  type: 'image' | 'text';
  asset?: string;
  x: number;
  y: number;
  width?: number;
  height?: number;
  text?: string;
}

export interface DialogDef {
  id: string;
  title: string;
  externalTitle?: string;
  type: DialogType;
  columns?: number;
  canCloseWithEscape?: boolean;
  afterAction?: 'close' | 'none' | 'wait_for_response';
  permission?: string;
  body: BodyElement[];
  inputs: DialogInput[];
  buttons: DialogButton[];
  exitButton?: DialogButton;
  rows?: number;
  filler?: string;
  slots?: MenuSlot[];
  background?: MenuBackground;
  canvas?: DrawnCanvas;
  elements?: DrawnElement[];
}

export const ACTION_TYPES: ActionType[] = [
  'open',
  'open_dialog',
  'open_menu',
  'player_command',
  'console_command',
  'message',
  'open_url',
  'suggest_command',
  'copy_to_clipboard',
  'sound',
  'close',
];

export function validateDialog(def: DialogDef): string[] {
  const errors: string[] = [];
  if (!/^[a-z0-9][a-z0-9/_-]*$/.test(def.id)) {
    errors.push('id must be lowercase letters, digits, -, _ or /');
  }
  if (!def.title.trim()) errors.push('title is required');
  if (def.type === 'confirmation' && def.buttons.length !== 2) {
    errors.push(`confirmation dialogs need exactly 2 buttons, got ${def.buttons.length}`);
  }
  if (def.type === 'notice' && def.buttons.length > 1) {
    errors.push('notice dialogs allow at most 1 button');
  }
  if (def.type === 'multi_action' && def.buttons.length === 0 && !def.exitButton) {
    errors.push('multi_action dialogs need at least 1 button or an exit button');
  }
  if (def.type === 'inventory') {
    const rows = def.rows ?? 3;
    if (rows < 1 || rows > 6) errors.push('rows must be between 1 and 6');
    const seen = new Set<number>();
    for (const item of def.slots ?? []) {
      if (item.slot < 0 || item.slot >= rows * 9) {
        errors.push(`slot ${item.slot} is outside a ${rows} row menu (0 to ${rows * 9 - 1})`);
      } else if (seen.has(item.slot)) {
        errors.push(`duplicate slot ${item.slot}`);
      }
      seen.add(item.slot);
      if (!item.material?.trim()) errors.push(`slot ${item.slot} needs a material`);
      if (item.amount !== undefined && (item.amount < 1 || item.amount > 64)) {
        errors.push(`slot ${item.slot} amount must be between 1 and 64`);
      }
      for (const action of [...item.actions, ...(item.rightActions ?? []), ...(item.shiftActions ?? [])]) {
        if (action.type !== 'close' && !action.value?.trim()) {
          errors.push(`slot ${item.slot} action '${action.type}' needs a value`);
        }
        if (action.type === 'open_url' && action.value && !/^https?:\/\//.test(action.value)) {
          errors.push(`slot ${item.slot} open_url must start with http:// or https://`);
        }
      }
    }
    const bg = def.background;
    if (bg) {
      if (!/^[a-z0-9][a-z0-9_-]*$/.test(bg.asset ?? '')) {
        errors.push('background asset must be lowercase letters, digits, - or _');
      }
      if (bg.offsetX !== undefined && (bg.offsetX < -256 || bg.offsetX > 256)) {
        errors.push('background offsetX must be between -256 and 256');
      }
      if (bg.offsetY !== undefined && (bg.offsetY < -128 || bg.offsetY > 256)) {
        errors.push('background offsetY must be between -128 and 256');
      }
      if (bg.height !== undefined && (bg.height < 1 || bg.height > 512)) {
        errors.push('background height must be between 1 and 512');
      } else if (bg.height !== undefined && bg.height < 13 - (bg.offsetY ?? 0)) {
        errors.push('background height is less than its ascent; raise height or offsetY');
      }
    }
  }
  if (def.type === 'drawn') {
    const canvas = def.canvas;
    if (!canvas) {
      errors.push('drawn dialogs need a canvas with width and height');
    } else {
      if (canvas.width < 64 || canvas.width > 512) errors.push('canvas width must be between 64 and 512');
      if (canvas.height < 32 || canvas.height > 512) errors.push('canvas height must be between 32 and 512');
      if (canvas.background && !/^[a-z0-9][a-z0-9_-]*$/.test(canvas.background)) {
        errors.push('canvas background asset must be lowercase letters, digits, - or _');
      }
      const elements = def.elements ?? [];
      if (elements.length > 64) errors.push(`drawn dialogs allow at most 64 elements, got ${elements.length}`);
      elements.forEach((element, i) => {
        const owner = `element ${i + 1}`;
        if (element.x < 0 || element.x >= canvas.width) errors.push(`${owner} x must be between 0 and ${canvas.width - 1}`);
        if (element.y < 0 || element.y >= canvas.height) errors.push(`${owner} y must be between 0 and ${canvas.height - 1}`);
        if (element.type === 'image') {
          if (!/^[a-z0-9][a-z0-9_-]*$/.test(element.asset ?? '')) {
            errors.push(`${owner} asset must be lowercase letters, digits, - or _`);
          }
          if (!element.width || element.width < 1 || element.width > 512) {
            errors.push(`${owner} width must be between 1 and 512`);
          } else if (element.x + element.width > canvas.width) {
            errors.push(`${owner} extends past the right edge of the canvas`);
          }
          if (!element.height || element.height < 1 || element.height > 512) {
            errors.push(`${owner} height must be between 1 and 512`);
          } else if (element.y + element.height > canvas.height) {
            errors.push(`${owner} extends past the bottom edge of the canvas`);
          }
        } else if (!element.text?.trim()) {
          errors.push(`${owner} text element needs text`);
        }
      });
    }
  }
  const keys = new Set<string>();
  for (const input of def.inputs) {
    if (!/^[A-Za-z0-9_]+$/.test(input.key)) {
      errors.push(`input key '${input.key}' must be letters, digits or _`);
    } else if (keys.has(input.key)) {
      errors.push(`duplicate input key '${input.key}'`);
    }
    keys.add(input.key);
    if (input.type === 'single_option' && !(input.options?.length)) {
      errors.push(`input '${input.key}' needs at least one option`);
    }
    if (input.type === 'number_range' && (input.min === undefined || input.max === undefined || input.min >= input.max)) {
      errors.push(`input '${input.key}' needs min less than max`);
    }
  }
  for (const button of [...def.buttons, ...(def.exitButton ? [def.exitButton] : [])]) {
    if (!button.label.trim()) errors.push('every button needs a label');
    for (const action of button.actions) {
      if (action.type !== 'close' && !action.value?.trim()) {
        errors.push(`button '${button.label}' action '${action.type}' needs a value`);
      }
      if (action.type === 'open_url' && action.value && !/^https?:\/\//.test(action.value)) {
        errors.push(`button '${button.label}' open_url must start with http:// or https://`);
      }
    }
  }
  return errors;
}

/** Drop empty optional fields so exported JSON stays clean. */
export function cleanDialog(def: DialogDef): DialogDef {
  const cleaned = JSON.parse(
    JSON.stringify(def, (key, value) => {
      if (value === '' || value === undefined) return undefined;
      if (Array.isArray(value) && value.length === 0) return undefined;
      if (key === 'glow' && value === false) return undefined;
      return value;
    }),
  ) as DialogDef;
  if (cleaned.background && !cleaned.background.asset) delete cleaned.background;
  if (cleaned.canvas && !cleaned.canvas.background) delete cleaned.canvas.background;
  return cleaned;
}
