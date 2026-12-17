// Mirrors shared/dialog.schema.json and the plugin's DialogDef record.

export type DialogType = 'notice' | 'confirmation' | 'multi_action';
export type BodyType = 'text' | 'item';
export type InputType = 'text' | 'bool' | 'single_option' | 'number_range';
export type ActionType =
  | 'open_dialog'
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
}

export const ACTION_TYPES: ActionType[] = [
  'open_dialog',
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
  return JSON.parse(
    JSON.stringify(def, (_key, value) => {
      if (value === '' || value === undefined) return undefined;
      return value;
    }),
  ) as DialogDef;
}
