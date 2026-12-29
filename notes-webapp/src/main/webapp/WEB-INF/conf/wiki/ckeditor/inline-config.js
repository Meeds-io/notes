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

  CKEDITOR.plugins.addExternal('toc','/notes/javascript/eXo/wiki/ckeditor/plugins/toc/','plugin.js');
  CKEDITOR.plugins.addExternal('linkBalloon', '/social/js/ckeditorPlugins/linkBalloon/', 'plugin.js');
  CKEDITOR.plugins.addExternal('insertImage','/notes/javascript/eXo/wiki/ckeditor/plugins/insertImage/','plugin.js');


  let extraPlugins = 'simpleLink,a11ychecker,balloonpanel,indent,indentblock,indentlist,codesnippet,sharedspace,copyformatting,table,tabletools,embedsemantic,' +
        'autolink,colordialog,emoji,link,font,justify,widget,contextmenu,tabletools,tableresize,toc,editorplaceholder,formatOption,linkBalloon,image2,insertImage,googleDocPastePlugin';

  let removePlugins = 'image,confirmBeforeReload,maximize,resize,autoembed,tagSuggester,attachImage';

  let configOptions = {};

  config.toolbar = [
    ['formatOption', 'Format', 'Bold', 'Italic', 'BulletedList', 'NumberedList', 'Blockquote', 'emoji', 'InsertContentLink'],
  ];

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
          config.toolbar[0].splice(config.toolbar[0].length - 1, 0, notesEditorExtension.extraToolbarItem);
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

  config.extraPlugins = `${extraPlugins},insertContentLink`;
  config.removePlugins = removePlugins;

  config.autoGrow_onStartup = true;
  config.autoGrow_minHeight = 165;
  config.autoGrow_maxHeight =  800;

  config.height = 165;
  // the paragraph styles follow the paragraph and the headings in the style list
  config.format_tags = 'p;h1;h2;h3;eyebrow;eyebrowDot;badge';
  config.format_eyebrow = { element: 'p', attributes: { 'class': 'text-eyebrow' } };
  config.format_eyebrowDot = { element: 'p', attributes: { 'class': 'text-eyebrow-dot' } };
  config.format_badge = { element: 'p', attributes: { 'class': 'text-badge' } };

  Object.keys(configOptions).forEach(k => config[k] = configOptions[k]);
};