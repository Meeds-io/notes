// force env when using the eXo Android app (the eXo Android app uses a custom user agent which
// is not known by CKEditor and which makes it not initialize the editor)
const oldEditorConfigFn = CKEDITOR.editorConfig;
CKEDITOR.editorConfig = function (config) {

  oldEditorConfigFn(config);

  // style inside the editor
  config.contentsCss = [];
  document.querySelectorAll('[skin-type=portal-skin]')
    .forEach(link => config.contentsCss.push(link.href));
  config.contentsCss.push(document.querySelector('#brandingSkin').href);
  config.contentsCss.push('/notes/ckeditorCustom/contents.css'); // load last

  const urlParams = new URLSearchParams(window.location.search);
  const webPageNote = urlParams.get('webPageNote') === 'true';

  CKEDITOR.plugins.addExternal('toc','/notes/javascript/eXo/wiki/ckeditor/plugins/toc/','plugin.js');
  CKEDITOR.plugins.addExternal('linkBalloon', '/social/js/ckeditorPlugins/linkBalloon/', 'plugin.js');
  CKEDITOR.plugins.addExternal('insertImage','/notes/javascript/eXo/wiki/ckeditor/plugins/insertImage/','plugin.js');
  CKEDITOR.plugins.addExternal('tableStyle','/notes/javascript/eXo/wiki/ckeditor/plugins/tableStyle/','plugin.js');

  const blocksToolbarGroup = [
    'Blockquote',
    'tagSuggester',
    'emoji',
    'insertImage',
    'Table',
    'EmbedSemantic',
    'CodeSnippet',
    'attachFile',
    'InsertContentLink'
  ];
  if (webPageNote) {
    blocksToolbarGroup.splice(blocksToolbarGroup.indexOf('tagSuggester'), 1);
    blocksToolbarGroup.splice(blocksToolbarGroup.indexOf('attachFile'), 1);
  }
  const toolbar = [
    {name: 'accessibility', items: ['A11ychecker']},
    {name: 'format', items: ['Format']},
    {name: 'fontsize', items: ['FontSize']},
    {
      name: 'basicstyles',
      groups: ['basicstyles', 'cleanup'],
      items: ['Bold', 'Italic', 'Underline', 'Strike', 'TextColor', 'RemoveFormat', 'CopyFormatting']
    },
    {
      name: 'paragraph',
      groups: ['align', 'list', 'indent'],
      items: ['JustifyLeft', 'JustifyCenter', 'JustifyRight', 'JustifyBlock', 'NumberedList', 'BulletedList', 'Outdent', 'Indent'],
    },
    {name: 'links', items: ['Link', 'Anchor']},
    {
      name: 'blocks',
      items: blocksToolbarGroup
    },
  ];
  const mobileToolbar = [
    {
      name: 'basicstyles',
      groups: ['basicstyles', 'cleanup'],
      items: ['Bold', 'Italic']
    },
    {
      name: 'paragraph',
      groups: ['list'],
      items: ['BulletedList','NumberedList'],
    },
    {
      name: 'blocks',
      items: ['Blockquote']
    },
  ];
  if (!webPageNote) {
    mobileToolbar[mobileToolbar.findIndex(item => item.name ==='blocks')].items.push('attachFile');
  }
  let extraPlugins = `a11ychecker,balloonpanel,indent,indentblock,indentlist,codesnippet,sharedspace,copyformatting,table,tabletools,embedsemantic,autolink,colordialog,emoji,link,font,justify,widget${!webPageNote && ',suggester,tagSuggester' || ''},contextmenu,tabletools,tableresize,tableStyle,toc,linkBalloon,image2,insertImage,vuetifyStyle,googleDocPastePlugin`;
  let removePlugins = `image,confirmBeforeReload,maximize,resize,autoembed${webPageNote && ',tagSuggester' || ''}`;

  let configOptions = {};

  require(['SHARED/extensionRegistry'], function(extensionRegistry) {
    const notesEditorExtensions = extensionRegistry.loadExtensions('NotesEditor', 'ckeditor-extensions');
    if (notesEditorExtensions?.length) {
      notesEditorExtensions.forEach(notesEditorExtension => {
        if (notesEditorExtension.extraPlugin) {
          extraPlugins = `${extraPlugins},${notesEditorExtension.extraPlugin}`;
        }
        if (notesEditorExtension.removePlugin) {
          removePlugins = `${extraPlugins},${notesEditorExtension.removePlugin}`;
        }
        if (notesEditorExtension.extraToolbarItem) {
          blocksToolbarGroup.splice(blocksToolbarGroup.length - 1, 0, notesEditorExtension.extraToolbarItem);
        }
        if (notesEditorExtension.extraMobileToolbarItem && !webPageNote) {
          mobileToolbar[mobileToolbar.findIndex(item => item.name ==='blocks')].items.push(notesEditorExtension.extraMobileToolbarItem);
        }
        if (notesEditorExtension?.configOptions) {
          configOptions = {
            ...configOptions,
            ...notesEditorExtension.configOptions,
          };
        }
      });
    }
  });

  if (window.innerWidth < 600) {
    config.toolbar = mobileToolbar;
  } else {
    config.toolbar = toolbar;
  }
  config.extraPlugins = `${extraPlugins},insertContentLink`;
  config.removePlugins = removePlugins;
  config.toolbarGroups = [
    { name: 'basicstyles', groups: [ 'basicstyles', 'cleanup' ] },
    { name: 'paragraph', groups: ['align', 'list', 'indent', ] },
    { name: 'links'},
    { name: 'blocks'},
  ];

  config.autoGrow_minHeight = 500;
  config.height = 'auto';
  config.format_tags = 'p;h1;h2;h3';

  Object.keys(configOptions).forEach(k => config[k] = configOptions[k]);

  // Whether the note is a personal one is known only once the note, or its
  // parent, is loaded, after this configuration is read: the people list asks
  // the editor each time it would open. Providers are registered by name for
  // the whole page, so this one gets its own name and leaves 'exo:people' as is
  const peopleProvider = config.suggester?.providers?.['exo:people'];
  if (peopleProvider) {
    config.suggester = Object.assign({}, config.suggester, {
      sourceProviders: ['notes:people'],
      providers: {
        'notes:people': function(query, callback) {
          if (config.isMentionBlocked?.()) {
            if (query?.length) {
              config.onMentionBlocked?.();
            }
            callback.call(this, []);
            // At.js opens its box to show 'Search in progress', then 'Not found'
            // on an empty answer: close it, so the list does not open at all
            this.$input?.atwho('hide');
          } else {
            peopleProvider.call(this, query, callback);
          }
        },
      },
    });
  }
};
