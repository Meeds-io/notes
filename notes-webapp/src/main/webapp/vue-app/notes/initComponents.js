import NotesOverview from './components/NotesOverview.vue';
import NotesActionsMenu from './components/menu/NotesActionsMenu.vue';
import NoteBreadcrumb from './components/NoteBreadcrumb.vue';
import NoteImportDrawer from './components/NoteImportDrawer.vue';
import AttachmentsNotesUploadInput from './components/importNotes/AttachmentsNotesUploadInput.vue';
import AttachmentsUploadedNotes from './components/importNotes/AttachmentsNotesUploaded.vue';
import AttachmentsNotesItem from './components/importNotes/AttachmentsNotesItem.vue';
import NoteFavoriteAction from './components/NoteFavoriteAction.vue';
import NoteContentTableItem from './components/NoteContentTableItem.vue';
import NotesTranslationMenu from './components/NotesTranslationMenu.vue';
import NotesActionMenuItems from './components/menu/NotesActionMenuItems.vue';
import NotesMobileActionMenu from './components/menu/NotesMobileActionMenu.vue';
import NoteTreeviewItemPrepend from './components/NoteTreeviewItemPrepend.vue';
import NoteContentView from './components/NoteContentView.vue';
import NoteEditorFeaturedImageDrawer from '../notes-rich-editor/components/note-properties/NoteEditorFeaturedImageDrawer.vue';
import NoteEditorMetadataDrawer from '../notes-rich-editor/components/note-properties/NoteEditorMetadataDrawer.vue';
import NotePage from './components/NotePage.vue';
import NotesAddPageMenu from './components/NotesAddPageMenu.vue';

const components = {
  'notes-overview': NotesOverview,
  'notes-page': NotePage,
  'notes-add-page-menu': NotesAddPageMenu,
  'notes-actions-menu': NotesActionsMenu,
  'note-breadcrumb': NoteBreadcrumb,
  'note-import-drawer': NoteImportDrawer,
  'attachments-notes-upload-input': AttachmentsNotesUploadInput,
  'attachments-uploaded-notes': AttachmentsUploadedNotes,
  'attachments-notes-item': AttachmentsNotesItem,
  'note-favorite-action': NoteFavoriteAction,
  'notes-translation-menu': NotesTranslationMenu,
  'note-content-table-item': NoteContentTableItem,
  'notes-action-menu-items': NotesActionMenuItems,
  'notes-mobile-action-menu': NotesMobileActionMenu,
  'note-content-view': NoteContentView,
  'note-treeview-item-prepend': NoteTreeviewItemPrepend,
  'note-featured-image-drawer': NoteEditorFeaturedImageDrawer,
  'note-editor-metadata-drawer': NoteEditorMetadataDrawer
};

for (const key in components) {
  Vue.component(key, components[key]);
}
