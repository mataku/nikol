let count = Number(nikol.data.read("count.txt") ?? "0");

nikol.register({
  render() {
    const onClick = () => {
      count++;
      nikol.data.write("count.txt", String(count));
    };
    return nikol.ui.button("add", [nikol.ui.text(String(count))], { onClick });
  },
});
