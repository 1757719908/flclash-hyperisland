part of '../general.dart';

/// The island shows one data row at a time. These are all the rows there are;
/// ticking them here is the same as using the island's own drop-down buttons.
class _IslandItems extends ConsumerStatefulWidget {
  const _IslandItems();

  @override
  ConsumerState<_IslandItems> createState() => _IslandItemsState();
}

class _IslandItemsState extends ConsumerState<_IslandItems> {
  final _metrics = <String>{};
  int _interval = 4;
  bool _loaded = false;

  static const _rows = [
    ('up', '上行'),
    ('down', '下行'),
    ('node', '节点'),
    ('quality', '质量'),
    ('delay', '延迟'),
    ('type', '类型'),
    ('mode', '出站方式'),
  ];

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final metrics = await App().getIslandSelection();
    final interval = await App().getIslandInterval();
    if (!mounted) return;
    setState(() {
      _metrics
        ..clear()
        ..addAll(metrics);
      _interval = interval;
      _loaded = true;
    });
  }

  @override
  Widget build(BuildContext context) {
    final l10n = context.appLocalizations;
    if (!_loaded) return const SizedBox.shrink();
    // 与其他设置项一样，用 generateGroup 让这几行连成一块（相邻行共享圆角/分隔线），
    // 而不是每行走成各自独立的卡片。
    return generateGroup([
      ..._rows.map(
        (row) => ListItem.checkbox(
          title: Text(row.$2),
          value: _metrics.contains(row.$1),
          onChanged: (checked) async {
            final next = {..._metrics};
            if (checked == true) {
              next.add(row.$1);
            } else {
              next.remove(row.$1);
            }
            setState(
              () => _metrics
                ..clear()
                ..addAll(next),
            );
            await App().setIslandSelection(next.toList());
          },
        ),
      ),
      ListItem.input(
        title: Text(l10n.islandInterval),
        subtitle: Text(l10n.islandIntervalDesc),
        dialogTitle: l10n.islandInterval,
        value: '$_interval',
        keyboardType: TextInputType.number,
        maxLength: 2,
        onChanged: (value) async {
          final seconds = int.tryParse(value ?? '');
          if (seconds == null || seconds < 1 || seconds > 10) return;
          setState(() => _interval = seconds);
          await App().setIslandInterval(seconds);
        },
        validator: (value) {
          final seconds = int.tryParse(value ?? '');
          if (seconds == null || seconds < 1 || seconds > 10) {
            return l10n.islandIntervalError;
          }
          return null;
        },
      ),
    ]);
  }
}
