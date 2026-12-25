<template>
  <div class="uploadFiles">
    <div class="d-flex align-center">
      <v-subheader class="text-sub-title pl-0 d-flex">
        {{ $t('notes.label.importNotes.upload') }}
      </v-subheader>
      <v-divider />
    </div>
    <div class="contentUpload d-flex flex-column">
      <div
        id="DropFileBox"
        ref="dropFileBox"
        class="dropFileBox py-10 ml-5 d-flex flex-column align-center theme--light"
        aria-controls
        @click="uploadFile">
        <i class="uiIconEcmsUploadVersion uiIcon32x32"></i>
        <v-subheader
          class="upload-drag-drop-label text-sub-title mt-3 d-flex flex-column">
          <span>{{ $t('notes.attachments.uploadOrDrop') }}</span>
          <span>({{ $t('notes.attachments.maxFileSize').replace('{0}', maxFileSize) }})</span>
        </v-subheader>
      </div>
      <div class="fileHidden d-none">
        <input
          ref="uploadInput"
          class="file"
          name="file"
          type="file"
          multiple="multiple"
          style="display:none"
          @change="handleFileUpload($refs.uploadInput.files)">
      </div>
    </div>
  </div>
</template>

<script>
export default {
  props: {
    attachments: {
      type: Array,
      default: () => []
    },
    maxFilesCount: {
      type: Number,
      default: parseInt(`${eXo.env.portal.maxToUpload}`)
    },
    maxFileSize: {
      type: Number,
      default: parseInt(`${eXo.env.portal.maxFileSize}`)
    },
  },
  data() {
    return {
      BYTES_IN_MB: 1048576,
      maxUploadInProgressCount: 2,
      uploadingFilesQueue: [],
      uploadingCount: 0,
      filesCountLimitError: false,
      fileSizeLimitError: false,
      fileSizeNullError: false,
      sameFileError: false,
      fileTypes: ['zip','application/zip','application/x-zip','application/x-zip-compressed'],
    };
  },
  computed: {
    maxFileSizeErrorLabel: function () {
      return this.$t('import.drawer.maxFileSize.error').replace('{0}', `${this.maxFileSize}`);
    },
    fileTypeErrorLabel: function () {
      return this.$t('import.drawer.fileType.error');
    },

  },
  methods: {
    uploadFile: function () {
      this.$refs.uploadInput.click();
    },
    handleFileUpload: function (files) {
      const newFilesArray = Array.from(files);

      newFilesArray.sort(function (file1, file2) {
        return file1.size - file2.size;
      });

      const newAttachedFiles = [];
      newFilesArray.forEach(file => {
        const controller = new AbortController();
        const signal = controller.signal;
        newAttachedFiles.push({
          originalFileObject: file,
          name: file.name,
          size: file.size,
          mimetype: file.type,
          uploadId: this.getNewUploadId(),
          uploadProgress: 0,
          isPublic: true,
          signal: signal
        });
      });

      newAttachedFiles.forEach(newFile => {
        this.queueUpload(newFile);
      });
      this.$refs.uploadInput.value = '';
    },
    getNewUploadId: function () {
      const maxUploadId = 100000;
      return Math.floor(Math.random() * maxUploadId);
    },
    queueUpload: function (file) {
      if (this.attachments.length >= this.maxFilesCount) {
        this.filesCountLimitError = true;
        return;
      }
      if ( !this.fileTypes.includes(file.mimetype) ) {
        this.$root.$emit('show-alert', {
          message: this.fileTypeErrorLabel,
          type: 'error',
        });
        return;
      }
      const fileSizeInMb = file.size / this.BYTES_IN_MB;
      if (fileSizeInMb > this.maxFileSize) {
        this.$root.$emit('show-alert', {
          message: this.maxFileSizeErrorLabel,
          type: 'error',
        });
        return;
      }

      if (fileSizeInMb === 0) {
        this.fileSizeNullError = true;
        window.setTimeout(() => this.fileSizeNullError = false, 2000);
        return;
      }

      const fileExists = this.attachments.some(f => f.name === file.name);
      if (fileExists) {
        this.sameFileError = true;
        return;
      }
      this.$root.$emit('add-new-uploaded-file', file);
      this.attachments.push(file);
      if (this.uploadingCount < this.maxUploadInProgressCount) {
        this.sendFileToServer(file);
      } else {
        this.uploadingFilesQueue.push(file);
      }
    },
    sendFileToServer(file) {
      if (!this.isRemoved(file)) {
        this.uploadingCount++;
        file.uploadPending = true;
        this.$uploadService.upload(file.originalFileObject, file.uploadId, file.signal)
          .then(uploadId => {
            if (!uploadId) {
              throw new Error('Upload request failed');
            }
            file.uploadAnswered = true;
          })
          .catch(() => this.handleUploadFailure(file))
          .finally(() => file.uploadPending = false);
        this.controlUpload(file);
      } else {
        this.processNextQueuedUpload();
      }
    },
    controlUpload(file) {
      if (file.aborted) {
        this.uploadingCount--;
        this.processNextQueuedUpload();
      } else {
        window.setTimeout(() => {
          if (file.uploadFailed) {
            return;
          } else if (this.isRemoved(file)) {
            this.controlUpload(file);
            return;
          }
          const sentWhileUploadPending = file.uploadPending;
          const sentAfterUploadAnswered = file.uploadAnswered;
          this.$uploadService.getUploadProgress(file.uploadId)
            .then(percent => {
              if (file.uploadFailed) {
                return;
              } else if (this.isRemoved(file)) {
                this.controlUpload(file);
                return;
              }
              // Only a poll sent after the upload request answered completes the file:
              // the server may still refuse a file whose body it has received
              file.uploadProgress = sentAfterUploadAnswered ? Number(percent) : Math.min(Number(percent), 99);
              if (!file.uploadProgress || file.uploadProgress < 100) {
                this.controlUpload(file);
              } else {
                this.uploadingCount--;
                this.processNextQueuedUpload();
              }
            })
            .catch(error => {
              if (file.uploadFailed) {
                return;
              } else if (this.isRemoved(file)) {
                this.controlUpload(file);
              } else if (sentWhileUploadPending && error?.message !== 'Upload error') {
                // the server knows an upload only once its request reaches it
                this.controlUpload(file);
              } else {
                this.handleUploadFailure(file);
              }
            });
        }, 200);
      }
    },
    processNextQueuedUpload: function () {
      if (this.uploadingFilesQueue.length > 0) {
        this.sendFileToServer(this.uploadingFilesQueue.shift());
      }
    },
    isRemoved(file) {
      // the list holds a file until the user removes it or picks another one
      if (!this.attachments.includes(file)) {
        file.aborted = true;
      }
      return file.aborted;
    },
    handleUploadFailure(file) {
      if (file.uploadFailed || this.isRemoved(file)) {
        return;
      }
      file.uploadFailed = true;
      this.removeAttachedFile(file);
      this.$root.$emit('show-alert', {
        message: this.$t('attachment.errorUpload.label'),
        type: 'error',
      });
      this.uploadingCount--;
      this.processNextQueuedUpload();
    },
    removeAttachedFile: function(file) {
      this.$root.$emit('delete-uploaded-file', file);
    },
  }
};
</script>
