extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'copyLink',
  labelKey: 'notes.menu.label.copyLink',
  icon: 'fas fa-link',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 10,
  enabled: (note) => note?.canView,
  action: (vm) => {
    if (vm.note.wikiType === 'user') {
      vm.note.url = `${eXo.env.portal.context}/${eXo.env.portal.portalName}/${eXo.env.portal.selectedNodeUri}/${vm.note.id}`;
    }
    navigator.clipboard.writeText(`${window.location.origin}${vm.note.url}`).then(() => {
      vm.$root.$emit('show-alert', {type: 'success', message: vm.$t('notes.alert.success.label.linkCopied')});
      vm.$root.$emit('close-action-menu');
    });
  }
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'manageCategories',
  labelKey: 'notes.menu.label.manageCategories',
  icon: 'fa-th-large',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 15,
  actionEvent: 'manage-note-categories',
  enabled: (note) => note?.canManage,
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'exportPdf',
  labelKey: 'notes.menu.label.exportPdf',
  icon: 'fas fa-file-pdf',
  sortable: true,
  cssClass: 'ps-2 pe-4 noteExportPdf action-menu-item',
  rank: 20,
  actionEvent: 'note-export-pdf',
  enabled: (note) => note?.canView,
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'noteHistory',
  labelKey: 'notes.menu.label.noteHistory',
  icon: 'fas fa-history',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 40,
  actionEvent: 'open-note-history',
  enabled: () => true,
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'noteProperties',
  labelKey: 'notes.menu.label.properties',
  icon: 'fas fa-th-list',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 45,
  actionEvent: 'open-note-properties',
  // Opened to every viewer: the drawer is read-only for whoever cannot manage the note
  enabled: (note) => !!note,
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'movePage',
  labelKey: 'notes.menu.label.movePage',
  icon: 'fas fa-arrows-alt',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 50,
  actionEvent: 'open-note-treeview',
  // canImport: the user may edit the note's notebook, which a move requires
  enabled: (note) => note?.parentPageId && note?.canImport
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'exportNotes',
  labelKey: 'notes.menu.label.export',
  icon: 'fas fa-sign-in-alt',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 50,
  actionEvent: 'open-note-treeview',
  // an export holds HTML only: a Markdown note would come back as rich text
  enabled: (note) => !note?.parentPageId && note?.syntax !== 'markdown/1.0'
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'importNotes',
  labelKey: 'notes.menu.label.import',
  icon: 'fas fa-sign-out-alt',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 60,
  actionEvent: 'open-note-import-drawer',
  enabled: (note) => !note?.parentPageId && note?.canImport && note?.syntax !== 'markdown/1.0'
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'duplicateNote',
  labelKey: 'notes.menu.label.duplicate',
  icon: 'fas fa-copy',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  rank: 70,
  actionEvent: 'duplicate-note',
  enabled: (note) => note?.parentPageId && note?.canManage
});
extensionRegistry.registerExtension('NotesMenu', 'menuActionMenu', {
  id: 'deleteNote',
  labelKey: 'notes.menu.label.delete',
  icon: 'fas fa-trash',
  sortable: true,
  cssClass: 'ps-2 pe-4 action-menu-item',
  iconCssClass: 'delete-option-color',
  rank: 80,
  actionEvent: 'delete-note',
  enabled: (note) => note?.parentPageId && note?.canManage
});
