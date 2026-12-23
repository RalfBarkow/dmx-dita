export default ({store, axios: http}) => ({

  contextCommands: {
    topic: topic => {
      if (topic.typeUri === 'dmx.dita.processor') {
        return [{
          label: 'Run',
          handler: id => {
            const topicmapId = store.getters.topicmapId
            // The window must be opened while the click is handled, otherwise the browser blocks it as a popup.
            // DITA-OT needs some seconds.
            const result = window.open('', '_blank')
            if (result) {
              result.document.write('<title>DITA</title><p>Creating the publication …</p>')
            }
            http.put(`/dita/process/${id}/topicmap/${topicmapId}`).then(response => {
              if (result) {
                result.location.replace(new URL(response.data.url, window.location.origin))
              }
            }).catch(error => {
              if (result) {
                result.close()
              }
              throw error     // the DMX Webclient shows the error message
            })
          }
        }]
      }
    }
  }
})
