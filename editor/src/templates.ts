import type { DialogDef } from './types';

export const TEMPLATES: DialogDef[] = [
  {
    id: 'welcome',
    title: '<gold>Welcome, {player}</gold>',
    type: 'multi_action',
    columns: 2,
    body: [
      { type: 'text', text: 'This menu is a native Minecraft dialog, built by DialogDeck.' },
      { type: 'item', material: 'COMPASS', amount: 1 },
    ],
    inputs: [],
    buttons: [
      { label: 'Menu', tooltip: 'Chest menu version', actions: [{ type: 'open', value: 'menu' }] },
      { label: 'Warps', tooltip: 'Go somewhere', actions: [{ type: 'open_dialog', value: 'warps' }] },
      { label: 'Rules', actions: [{ type: 'open_dialog', value: 'rules' }] },
      { label: 'Settings', actions: [{ type: 'open_dialog', value: 'settings' }] },
      { label: 'Website', actions: [{ type: 'open_url', value: 'https://lmnts.me' }] },
    ],
    exitButton: { label: 'Close', actions: [{ type: 'close' }] },
  },
  {
    id: 'warps',
    title: '<aqua>Warps</aqua>',
    type: 'multi_action',
    columns: 2,
    body: [{ type: 'text', text: 'Pick a destination.' }],
    inputs: [],
    buttons: [
      { label: 'Spawn', actions: [{ type: 'player_command', value: 'spawn' }] },
      { label: 'Home', actions: [{ type: 'player_command', value: 'home' }] },
      { label: 'Back', actions: [{ type: 'open_dialog', value: 'welcome' }] },
    ],
    exitButton: { label: 'Close', actions: [{ type: 'close' }] },
  },
  {
    id: 'rules',
    title: '<red>Server rules</red>',
    type: 'notice',
    body: [
      { type: 'text', text: '1. Be decent to each other.' },
      { type: 'text', text: '2. No griefing, no stealing.' },
    ],
    inputs: [],
    buttons: [
      {
        label: 'Got it',
        actions: [
          { type: 'sound', value: 'minecraft:ui.button.click' },
          { type: 'close' },
        ],
      },
    ],
  },
  {
    id: 'settings',
    title: '<light_purple>Settings</light_purple>',
    type: 'confirmation',
    body: [{ type: 'text', text: 'Every native input type in one dialog.' }],
    inputs: [
      { key: 'nickname', type: 'text', label: 'Nickname', maxLength: 32, width: 200 },
      { key: 'notifications', type: 'bool', label: 'Notifications', initialBool: true, onTrue: 'on', onFalse: 'off' },
      {
        key: 'chat_color',
        type: 'single_option',
        label: 'Chat color',
        width: 200,
        options: [
          { id: 'white', label: 'White', initial: true },
          { id: 'gold', label: 'Gold' },
          { id: 'aqua', label: 'Aqua' },
        ],
      },
      { key: 'volume', type: 'number_range', label: 'Volume', min: 0, max: 100, initialNumber: 50, step: 5, width: 200 },
    ],
    buttons: [
      {
        label: '<green>Save</green>',
        actions: [
          {
            type: 'message',
            value:
              '<green>Saved.</green> Nickname: {input:nickname}, notifications {input:notifications}, chat color {input:chat_color}, volume {input:volume}.',
          },
        ],
      },
      { label: '<red>Cancel</red>', actions: [{ type: 'close' }] },
    ],
  },
  {
    id: 'menu',
    title: '<gold>Server menu</gold>',
    type: 'inventory',
    rows: 3,
    filler: 'GRAY_STAINED_GLASS_PANE',
    background: { asset: 'example_hub' },
    body: [],
    inputs: [],
    buttons: [],
    slots: [
      {
        slot: 10,
        material: 'NETHER_STAR',
        name: '<gold>Welcome</gold>',
        lore: ['<gray>Open the welcome dialog.</gray>'],
        glow: true,
        actions: [{ type: 'open', value: 'welcome' }],
      },
      {
        slot: 12,
        material: 'COMPASS',
        name: '<aqua>Warps</aqua>',
        lore: ['<gray>Left click: warp list.</gray>', '<gray>Right click: teleport to spawn.</gray>'],
        actions: [{ type: 'open', value: 'warps' }],
        rightActions: [
          { type: 'player_command', value: 'spawn' },
          { type: 'close' },
        ],
      },
      {
        slot: 14,
        material: 'BOOK',
        name: '<red>Rules</red>',
        lore: ['<gray>The short version.</gray>'],
        actions: [{ type: 'open', value: 'rules' }],
      },
      {
        slot: 16,
        material: 'COMPARATOR',
        name: '<light_purple>Settings</light_purple>',
        lore: ['<gray>Try the input fields.</gray>'],
        actions: [{ type: 'open', value: 'settings' }],
      },
      { slot: 22, material: 'BARRIER', name: '<red>Close</red>', actions: [{ type: 'close' }] },
    ],
  },
];

export function blankDialog(id: string): DialogDef {
  return {
    id,
    title: 'New dialog',
    type: 'multi_action',
    columns: 2,
    body: [{ type: 'text', text: 'Say something.' }],
    inputs: [],
    buttons: [{ label: 'OK', actions: [{ type: 'close' }] }],
  };
}
