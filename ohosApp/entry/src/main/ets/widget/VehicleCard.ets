const storage = new LocalStorage();

/** 车况卡片：标题 / 续航 / 电量 / 状态。文字都由共享层拼好，这里只负责画 */
@Entry(storage)
@Component
struct VehicleCard {
  @LocalStorageProp('title') title: string = '';
  @LocalStorageProp('value') value: string = '';
  @LocalStorageProp('unit') unit: string = '';
  @LocalStorageProp('progress') progress: number = -1;
  @LocalStorageProp('progressText') progressText: string = '';
  @LocalStorageProp('status') status: string = '';
  @LocalStorageProp('footer') footer: string = '';
  @LocalStorageProp('hint') hint: string = '';
  @LocalStorageProp('link') link: string = '';

  build() {
    Column() {
      if (this.title.length === 0) {
        Text(this.hint.length > 0 ? this.hint : $r('app.string.widget_empty'))
          .fontSize(14)
          .fontColor($r('app.color.widget_text_secondary'))
          .textAlign(TextAlign.Center)
          .width('100%')
          .height('100%')
      } else {
        this.Content()
      }
    }
    .width('100%')
    .height('100%')
    .padding(12)
    .backgroundColor($r('app.color.widget_background'))
    .onClick(() => {
      postCardAction(this, { action: 'router', abilityName: 'EntryAbility', params: { link: this.link } });
    })
  }

  @Builder
  Content() {
    Row({ space: 6 }) {
      Text(this.title)
        .fontSize(14)
        .fontWeight(FontWeight.Bold)
        .fontColor($r('app.color.widget_text'))
        .maxLines(1)
        .textOverflow({ overflow: TextOverflow.Ellipsis })
        .layoutWeight(1)
      Text(this.status)
        .fontSize(12)
        .fontColor($r('app.color.widget_text_secondary'))
        .maxLines(1)
    }
    .width('100%')

    Row({ space: 4 }) {
      Text(this.value)
        .fontSize(32)
        .fontWeight(FontWeight.Bold)
        .fontColor($r('app.color.widget_text'))
        .maxLines(1)
      Text(this.unit)
        .fontSize(13)
        .fontColor($r('app.color.widget_text_secondary'))
    }
    .alignItems(VerticalAlign.Center)
    .width('100%')
    .layoutWeight(1)

    if (this.progress >= 0) {
      Row({ space: 8 }) {
        Progress({ value: this.progress, total: 100, type: ProgressType.Linear })
          .color($r('app.color.widget_brand'))
          .backgroundColor($r('app.color.widget_track'))
          .style({ strokeWidth: 6 })
          .layoutWeight(1)
        Text(this.progressText)
          .fontSize(13)
          .fontColor($r('app.color.widget_text'))
      }
      .width('100%')
    }

    Text(this.footer)
      .fontSize(11)
      .fontColor($r('app.color.widget_text_secondary'))
      .maxLines(1)
      .textOverflow({ overflow: TextOverflow.Ellipsis })
      .width('100%')
      .margin({ top: 6 })
  }
}
