# Lifora UI guidelines: buttons, icons and labels

Based on Material Design 3, Apple Human Interface Guidelines and WCAG 2.2. `UiRulesTest` enforces the code parts.

## 1. Icon-only for well-known actions
| Action | Icon (Material) | Name (EN / BN) |
|---|---|---|
| Add | `Add` | Add / যোগ |
| Edit | `Edit` | Edit / এডিট |
| Delete | `DeleteOutline` | Delete / মুছুন |
| Share | `Share` | Share / শেয়ার |
| Search | `Search` | Search / খুঁজুন |
| Close / remove | `Close` | Close / বন্ধ, Remove / সরান |
| Back | `ArrowBack` | Back / ফিরে যান |
| More | `MoreVert` | More / আরও |
| Filter / sort | `FilterList` / `Sort` | Filter / ফিল্টার |
| Copy | `ContentCopy` | Copy / কপি |
| Camera / mic | `PhotoCamera` / `Mic` | Camera / ক্যামেরা, Voice / ভয়েস |
| Confirm | `Check` | Add / যোগ, Done / সম্পন্ন |
| AI | `AutoAwesome` | AI |

One icon has one meaning everywhere.

## 2. Every icon-only action has a name
Use `ActionIcon(icon, description, onClick)` (or `GlassIconButton`). The description is read by screen readers and shown
as a tooltip on long press. Never use `IconButton` directly and never pass `null` as the description.

## 3. Text labels: 1-2 words, verb first
Save, Cancel, Delete, Done, Undo, Restore, Back up, Connect, Unlock, Retry. Use the shared words in `core/ui` strings
(`action_*`) so one action has one name across the app. No sentences on buttons; explanations go in supporting text or
an InfoTip.

## 4. InfoTip (ⓘ) only for hard or risky things
Master password and recovery code, backup password and restore, sync conflicts, AI keys and costs, autofill, phone
modes, zakat nisab. Not for ordinary actions.

## 5. Placement
Main action: floating button at the bottom right. Top bar: at most two icons, the rest under More (⋮).
Reversible destructive actions: act at once and offer Undo; irreversible ones: confirm with a dialog whose button says
what happens ("Delete").

## 6. Size and contrast
Touch targets at least 48 dp; text contrast at least 4.5:1.
