export class LatestRequest {
  sequence = 0;
  async run(work) {
    const sequence = ++this.sequence;
    try {
      const result = await work();
      return sequence === this.sequence ? result : null;
    } catch (error) {
      if (sequence === this.sequence) throw error;
      return null;
    }
  }
}
